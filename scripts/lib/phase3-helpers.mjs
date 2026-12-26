/**
 * Helpers shared by verify-phase3.mjs (real boards) and verify-phase3-scenarios.mjs (fake boards):
 * protect the user's data, set known preferences, run discovery and wait for the result, clean up.
 */
import { createHmac } from 'node:crypto';
import { GATEWAY, assert, env, http, sleep } from './verify-common.mjs';

export const API = `${GATEWAY}/api/v1`;
export const NAME_PREFIX = 'verify-phase3 ';

export const j = (r) => r.json;

/** What the script needs from you: nothing it would have to overwrite. Returns the backup used by restore(). */
export async function protectUserData({ allowData }) {
  const watchlist = j(await http(`${API}/watchlist`));
  const jobs = j(await http(`${API}/jobs?size=1&status=ALL`));
  const prefs = j(await http(`${API}/preferences`));
  const schedules = j(await http(`${API}/schedules`));
  const hasData = watchlist.length > 0 || jobs.totalItems > 0;
  if (hasData && !allowData) {
    console.error(
      `\nYour installation already has ${watchlist.length} company(ies) on the watchlist and ${jobs.totalItems} discovered job(s).\n` +
        'The test needs a quiet system: with --yes it temporarily disables your watchlist entries, replaces your job preferences and\n' +
        'your schedule with test values, and puts everything back afterwards. Jobs it creates are deleted again.\n' +
        'Run again with --yes to allow that.\n'
    );
    process.exit(3);
  }
  return { watchlist, prefs, schedules, jobsBefore: jobs.totalItems };
}

export async function restore(backup) {
  for (const c of backup.watchlist) {
    await http(`${API}/watchlist/${c.id}`, { method: 'PUT', body: { name: c.name, enabled: c.enabled, notes: c.notes } });
  }
  await http(`${API}/preferences`, { method: 'PUT', body: backup.prefs });
  for (const s of backup.schedules) {
    await http(`${API}/schedules/${s.id}`, { method: 'PUT', body: { runTimes: s.runTimes, timezone: s.timezone, enabled: s.enabled, catchUpHours: s.catchUpHours } });
  }
}

/** Disables the user's own entries so a test run touches only the test companies. */
export async function quietWatchlist(backup) {
  for (const c of backup.watchlist) {
    await http(`${API}/watchlist/${c.id}`, { method: 'PUT', body: { name: c.name, enabled: false, notes: c.notes } });
  }
}

export function testPreferences(overrides = {}) {
  return {
    minSalary: null, maxSalary: null, salaryCurrency: 'INR', minExperienceYears: null, maxExperienceYears: null, postedWithinDays: null,
    roles: [{ category: 'Verify', title: 'Software Engineer', enabled: true }],
    locations: [], workModes: [], requiredSkills: [], optionalSkills: [], companySizes: [], companyTypes: [], industries: [], employmentTypes: [],
    excludedCompanies: [], excludedTitles: [], excludedKeywords: [],
    ...overrides,
  };
}

export const setPreferences = (overrides) => http(`${API}/preferences`, { method: 'PUT', body: testPreferences(overrides) });

/** Starts a run and waits until it is no longer RUNNING. Returns the run detail ({run, sources}). */
export async function runDiscovery(timeoutMs = 180000) {
  const start = await http(`${API}/discovery/runs`, { method: 'POST' });
  assert(start.status === 202, `starting a run returned HTTP ${start.status}: ${start.text.slice(0, 200)}`);
  return waitForRun(start.json.id, timeoutMs);
}

export async function waitForRun(id, timeoutMs = 180000) {
  const end = Date.now() + timeoutMs;
  while (Date.now() < end) {
    const d = await http(`${API}/discovery/runs/${id}`);
    if (d.json?.run && d.json.run.status !== 'RUNNING') return d.json;
    await sleep(1500);
  }
  throw new Error(`run ${id} did not finish within ${timeoutMs / 1000}s`);
}

export function sourceOf(detail, companyName) {
  const s = detail.sources.find((x) => x.companyName === companyName);
  assert(s, `the run has no entry for "${companyName}" (has: ${detail.sources.map((x) => x.companyName).join(', ')})`);
  return s;
}

export async function addCompany(name, body) {
  const r = await http(`${API}/watchlist`, { method: 'POST', body: { name: NAME_PREFIX + name, ...body } });
  assert(r.status === 201, `adding ${name} returned HTTP ${r.status}: ${r.text.slice(0, 200)}`);
  return r.json;
}

export async function removeTestCompanies() {
  const list = j(await http(`${API}/watchlist`));
  for (const c of list.filter((x) => x.name.startsWith(NAME_PREFIX))) {
    await http(`${API}/watchlist/${c.id}?deleteJobs=true`, { method: 'DELETE' });
  }
}

export const jobsOf = async (companyId, status = 'ALL', size = 100) => j(await http(`${API}/jobs?companyId=${companyId}&status=${status}&size=${size}&sort=title,asc`));

/** A service token, signed with JWT_SECRET exactly like ServiceTokenIssuer does (to prove role separation). */
export function mintToken(subject, roles, ttlSeconds = 120) {
  const b64 = (o) => Buffer.from(JSON.stringify(o)).toString('base64url');
  const now = Math.floor(Date.now() / 1000);
  const head = b64({ alg: 'HS256', typ: 'JWT' });
  const body = b64({ iss: 'job-automation', sub: subject, roles, iat: now, exp: now + ttlSeconds, jti: Math.random().toString(36).slice(2) });
  const sig = createHmac('sha256', env.JWT_SECRET).update(`${head}.${body}`).digest('base64url');
  return `${head}.${body}.${sig}`;
}
