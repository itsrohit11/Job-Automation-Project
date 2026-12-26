/**
 * Shared helpers for the verify-phase*.mjs scripts: configuration from .env, an HTTP helper that adds the
 * login token for gateway calls, a tiny test runner, log-file readers and a PASS/FAIL report.
 * Node 20.11+, no npm packages.
 */
import { existsSync, readFileSync } from 'node:fs';
import path from 'node:path';
import { setTimeout as sleep } from 'node:timers/promises';

export const root = path.resolve(import.meta.dirname, '..', '..');
export { sleep };

// ---- configuration -------------------------------------------------------------------------
export const env = { ...process.env };
const envFile = path.join(root, '.env');
if (!existsSync(envFile)) {
  console.error('No .env file found in', root, '\nRun: node scripts/generate-secrets.mjs');
  process.exit(2);
}
for (const raw of readFileSync(envFile, 'utf8').split(/\r?\n/)) {
  const line = raw.trim();
  if (!line || line.startsWith('#') || !line.includes('=')) continue;
  const i = line.indexOf('=');
  const key = line.slice(0, i).trim();
  if (!(key in env)) env[key] = line.slice(i + 1).trim();
}

export const GATEWAY = env.GATEWAY_URL ?? 'http://localhost:8080';
export const EUREKA = env.EUREKA_BASE ?? 'http://localhost:8761';
export const RABBIT_API = env.RABBIT_API ?? 'http://localhost:15672/api';
export const LOG_DIR = path.resolve(root, env.LOG_DIR ?? './logs');
export const rabbitAuth = 'Basic ' + Buffer.from(`${env.RABBITMQ_USER}:${env.RABBITMQ_PASSWORD}`).toString('base64');

// ---- session (login token added automatically to gateway calls) ------------------------------
export const session = { accessToken: null, refreshToken: null };

export async function login(username = env.APP_ADMIN_USERNAME ?? 'admin', password = env.APP_ADMIN_PASSWORD) {
  const r = await http(`${GATEWAY}/api/v1/auth/login`, { method: 'POST', body: { username, password }, auth: false });
  assert(r.status === 200, `login returned HTTP ${r.status}: ${r.text.slice(0, 160)}`);
  session.accessToken = r.json.accessToken;
  session.refreshToken = r.json.refreshToken;
  return r.json;
}

// ---- test runner ---------------------------------------------------------------------------
export const results = [];

export async function check(name, fn) {
  const started = Date.now();
  try {
    const detail = await fn();
    results.push({ name, ok: true, detail: detail ?? '', ms: Date.now() - started });
  } catch (err) {
    results.push({ name, ok: false, detail: err instanceof Error ? err.message : String(err), ms: Date.now() - started });
  }
}

export function assert(condition, message) {
  if (!condition) throw new Error(message);
}

export const uid = () => `verify-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 6)}`;

/** @param {{method?:string, headers?:object, body?:any, auth?:boolean}} opts auth:false = never send the token */
export async function http(url, { method = 'GET', headers = {}, body, auth = true } = {}) {
  const h = { ...(body !== undefined ? { 'Content-Type': 'application/json' } : {}), ...headers };
  if (auth && session.accessToken && url.startsWith(GATEWAY) && !('Authorization' in h)) {
    h.Authorization = `Bearer ${session.accessToken}`;
  }
  const res = await fetch(url, {
    method,
    headers: h,
    body: body !== undefined ? (typeof body === 'string' ? body : JSON.stringify(body)) : undefined,
    signal: AbortSignal.timeout(20000),
  });
  const text = await res.text();
  let json;
  try {
    json = text ? JSON.parse(text) : undefined;
  } catch {
    /* not JSON */
  }
  return { status: res.status, headers: res.headers, text, json };
}

export const rabbit = (p) => http(`${RABBIT_API}${p}`, { headers: { Authorization: rabbitAuth }, auth: false });

export async function waitFor(description, fn, timeoutMs = 30000, intervalMs = 1000) {
  const end = Date.now() + timeoutMs;
  let last;
  while (Date.now() < end) {
    last = await fn();
    if (last.done) return last.value;
    await sleep(intervalMs);
  }
  throw new Error(`timed out after ${timeoutMs / 1000}s waiting for ${description}${last?.note ? ` (${last.note})` : ''}`);
}

export function readLogLines(service, file = 'app.log') {
  const p = path.join(LOG_DIR, service, file);
  if (!existsSync(p)) return [];
  return readFileSync(p, 'utf8')
    .split('\n')
    .filter(Boolean)
    .map((l) => {
      try {
        return JSON.parse(l);
      } catch {
        return { message: l };
      }
    });
}

export function readLogText(service, file = 'app.log') {
  const p = path.join(LOG_DIR, service, file);
  return existsSync(p) ? readFileSync(p, 'utf8') : '';
}

export function report(title) {
  const width = Math.max(...results.map((r) => r.name.length));
  console.log(`\n${title}\n${'='.repeat(width + 14)}`);
  for (const r of results) {
    console.log(`${r.ok ? 'PASS' : 'FAIL'}  ${r.name.padEnd(width)}  ${r.ok ? r.detail : '→ ' + r.detail}`);
  }
  const failed = results.filter((r) => !r.ok).length;
  console.log('='.repeat(width + 14));
  console.log(`${results.length - failed}/${results.length} checks passed`);
  return failed;
}
