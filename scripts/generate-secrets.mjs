#!/usr/bin/env node
/**
 * Creates or completes .env with strong random secrets.
 *
 *   node scripts/generate-secrets.mjs
 *
 * - No .env yet: copies .env.example and replaces every "change-me" placeholder with a random value.
 * - .env exists: adds keys that are missing and replaces placeholders; values you already set are never changed
 *   (changing a database password in .env without recreating the MySQL volume would lock the services out).
 * Needs Node 20+. Nothing is sent anywhere; the file stays on this machine.
 */
import { randomBytes } from 'node:crypto';
import { existsSync, readFileSync, writeFileSync } from 'node:fs';
import path from 'node:path';

const root = path.resolve(import.meta.dirname, '..');
const examplePath = path.join(root, '.env.example');
const envPath = path.join(root, '.env');

if (!existsSync(examplePath)) {
  console.error('.env.example not found in', root);
  process.exit(2);
}

const token = (bytes) => randomBytes(bytes).toString('base64url');

/** Chooses a random value that suits the key. */
function generate(key) {
  if (key === 'JWT_SECRET') return token(48); // 64 characters, 384 bits
  if (key === 'APP_ADMIN_PASSWORD') return token(15); // 20 characters
  return token(18); // 24 characters for database and broker passwords
}

function parse(text) {
  const map = new Map();
  for (const raw of text.split(/\r?\n/)) {
    const line = raw.trim();
    if (!line || line.startsWith('#') || !line.includes('=')) continue;
    const i = line.indexOf('=');
    map.set(line.slice(0, i).trim(), line.slice(i + 1).trim());
  }
  return map;
}

const exampleText = readFileSync(examplePath, 'utf8');
const example = parse(exampleText);
const created = !existsSync(envPath);
const current = created ? new Map() : parse(readFileSync(envPath, 'utf8'));

const generated = [];
const added = [];
let adminPassword = null;

const isPlaceholder = (v) => v === undefined || v === '' || v.toLowerCase().includes('change-me');

// Start from the existing file (so comments and order survive) or from the example.
let output = created ? exampleText : readFileSync(envPath, 'utf8');
if (!output.endsWith('\n')) output += '\n';

for (const [key, exampleValue] of example) {
  const have = current.get(key);
  const needsSecret = exampleValue.toLowerCase().includes('change-me');
  if (created || have === undefined) {
    const value = needsSecret ? generate(key) : exampleValue;
    if (created) {
      output = output.replace(new RegExp(`^${key}=.*$`, 'm'), `${key}=${value}`);
    } else {
      output += `${key}=${value}\n`;
      added.push(key);
    }
    if (needsSecret) generated.push(key);
    if (key === 'APP_ADMIN_PASSWORD' && needsSecret) adminPassword = value;
  } else if (needsSecret && isPlaceholder(have)) {
    const value = generate(key);
    output = output.replace(new RegExp(`^${key}=.*$`, 'm'), `${key}=${value}`);
    generated.push(key);
    if (key === 'APP_ADMIN_PASSWORD') adminPassword = value;
  }
}

if (generated.length === 0 && added.length === 0) {
  console.log('.env is already complete. Nothing changed.');
  process.exit(0);
}

writeFileSync(envPath, output, { mode: 0o600 });
console.log(created ? 'Created .env with random secrets.' : 'Updated .env (existing real values were not touched).');
if (added.length) console.log('Keys added:      ', added.join(', '));
if (generated.length) console.log('Secrets generated:', generated.join(', '));
if (adminPassword) {
  const user = (current.get('APP_ADMIN_USERNAME') ?? example.get('APP_ADMIN_USERNAME') ?? 'admin');
  console.log(`\nSign-in for the app (shown once, also stored in .env):\n  username: ${user}\n  password: ${adminPassword}\n`);
}
if (!(current.get('ANTHROPIC_API_KEY') ?? '').trim()) console.log('AI analysis: put your Anthropic API key after ANTHROPIC_API_KEY= in .env to switch it on (it is skipped while the key is empty).');
console.log('Keep .env private: it is git-ignored and must never be shared or committed.');
