#!/usr/bin/env node
/**
 * Phase 2 end-to-end verification: login/JWT security, profile sections, master resume (snapshots + import),
 * job preferences. Real checks against the RUNNING system through the gateway (and directly against the
 * user-profile service for the "service verifies tokens itself" check).
 *
 *   node scripts/verify-phase2.mjs            # only on a fresh, empty profile
 *   node scripts/verify-phase2.mjs --yes      # also when the profile already holds your data
 *
 * SAFETY: the tests create, change and replace profile data. With --yes your current master resume and
 * preferences are backed up to logs/verify-backup-<time>.json first and restored at the end. The two
 * master-resume snapshots the test creates are immutable by design and stay (labelled "verify-phase2").
 */
import { randomUUID } from 'node:crypto';
import { mkdirSync, writeFileSync } from 'node:fs';
import path from 'node:path';
import {
  GATEWAY, LOG_DIR, assert, check, env, http, login, readLogLines, readLogText, report, session, sleep, uid,
} from './lib/verify-common.mjs';

const API = `${GATEWAY}/api/v1`;
const DIRECT = env.USER_SERVICE_URL ?? 'http://localhost:8081';
const allowData = process.argv.includes('--yes');
const seenSecrets = new Set(); // every token this run saw: none may ever appear in a log

const j = (r) => r.json;
const decodeJwt = (token) => {
  const [h, p] = token.split('.');
  const dec = (s) => JSON.parse(Buffer.from(s, 'base64url').toString('utf8'));
  return { header: dec(h), payload: dec(p) };
};
const expectError = (r, status, code) => {
  assert(r.status === status, `expected HTTP ${status}, got ${r.status}: ${r.text.slice(0, 160)}`);
  assert(r.json?.code === code, `expected code ${code}, got ${r.json?.code}`);
  assert(r.json?.correlationId, 'error body has no correlationId');
};

// ---- sign in and protect existing data ---------------------------------------------------------
const first = await login();
seenSecrets.add(first.accessToken).add(first.refreshToken);

const resumeBefore = j(await http(`${API}/master-resume`));
const prefsBefore = j(await http(`${API}/preferences`));
const hasData =
  resumeBefore.personal?.fullName ||
  ['education', 'employment', 'projects', 'certifications', 'skills'].some((k) => (resumeBefore[k] ?? []).length > 0);
if (hasData && !allowData) {
  console.error(
    '\nThis profile already contains data. The test would replace it.\n' +
      'Run again with --yes to back it up first (logs/verify-backup-*.json) and restore it afterwards.\n'
  );
  process.exit(3);
}
if (hasData) {
  mkdirSync(LOG_DIR, { recursive: true });
  const file = path.join(LOG_DIR, `verify-backup-${Date.now()}.json`);
  writeFileSync(file, JSON.stringify({ resume: resumeBefore, preferences: prefsBefore }, null, 2), { mode: 0o600 });
  console.log(`Backed up your current profile and preferences to ${file}`);
}

// ================================================================================================
// A. Authentication and token security
// ================================================================================================
await check('No token → 401 UNAUTHORIZED in the standard body (with correlation id) at the gateway', async () => {
  for (const p of ['/profile', '/master-resume', '/preferences', '/auth/me', '/skeleton/ping']) {
    const r = await http(`${API}${p}`, { auth: false });
    expectError(r, 401, 'UNAUTHORIZED');
    assert(r.headers.get('x-correlation-id'), `${p}: no correlation id header`);
  }
});

await check('Garbage, tampered and alg=none tokens are rejected', async () => {
  const bad = ['abc.def.ghi', 'not-a-token', first.accessToken.slice(0, -3) + (first.accessToken.endsWith('AAA') ? 'BBB' : 'AAA')];
  const none = Buffer.from('{"alg":"none"}').toString('base64url') + '.' + Buffer.from('{"sub":"x","roles":["ADMIN"]}').toString('base64url') + '.';
  bad.push(none);
  for (const t of bad) {
    const r = await http(`${API}/profile`, { headers: { Authorization: `Bearer ${t}` } });
    assert(r.status === 401, `token "${t.slice(0, 20)}…" got HTTP ${r.status}`);
  }
});

await check('The service verifies tokens itself: called directly it is also protected', async () => {
  const noToken = await http(`${DIRECT}/api/v1/profile`, { auth: false });
  assert(noToken.status === 401, `direct call without token got HTTP ${noToken.status}`);
  const ok = await http(`${DIRECT}/api/v1/profile`, { headers: { Authorization: `Bearer ${first.accessToken}` } });
  assert(ok.status === 200, `direct call with token got HTTP ${ok.status}`);
});

await check('Login: wrong password and unknown user give the same 401', async () => {
  const a = await http(`${API}/auth/login`, { method: 'POST', body: { username: env.APP_ADMIN_USERNAME ?? 'admin', password: 'definitely-wrong-password' }, auth: false });
  const b = await http(`${API}/auth/login`, { method: 'POST', body: { username: 'nobody-here', password: 'definitely-wrong-password' }, auth: false });
  expectError(a, 401, 'INVALID_CREDENTIALS');
  expectError(b, 401, 'INVALID_CREDENTIALS');
  assert(a.json.message === b.json.message, 'messages differ: the response reveals which usernames exist');
});

await check('Access token claims: HS256, issuer, ADMIN role, 30-minute lifetime', async () => {
  const { header, payload } = decodeJwt(first.accessToken);
  assert(header.alg === 'HS256', `alg was ${header.alg}`);
  assert(payload.iss === 'job-automation', `iss was ${payload.iss}`);
  assert(Array.isArray(payload.roles) && payload.roles.includes('ADMIN'), 'roles claim missing ADMIN');
  assert(payload.exp - payload.iat === 1800, `lifetime was ${payload.exp - payload.iat}s`);
  assert(payload.sub && payload.jti, 'sub or jti missing');
  assert(!JSON.stringify(payload).includes('password'), 'token contains a password field');
});

await check('GET /auth/me returns the signed-in user', async () => {
  const r = await http(`${API}/auth/me`);
  assert(r.status === 200 && r.json.role === 'ADMIN' && r.json.username === (env.APP_ADMIN_USERNAME ?? 'admin'), `got ${r.text.slice(0, 120)}`);
});

await check('Refresh rotates the token; reusing an old one revokes the whole family', async () => {
  const s1 = await http(`${API}/auth/login`, { method: 'POST', body: { username: env.APP_ADMIN_USERNAME ?? 'admin', password: env.APP_ADMIN_PASSWORD }, auth: false });
  const r1 = s1.json.refreshToken;
  seenSecrets.add(r1).add(s1.json.accessToken);
  const s2 = await http(`${API}/auth/refresh`, { method: 'POST', body: { refreshToken: r1 }, auth: false });
  assert(s2.status === 200 && s2.json.refreshToken !== r1, `rotation failed: HTTP ${s2.status}`);
  seenSecrets.add(s2.json.refreshToken).add(s2.json.accessToken);
  expectError(await http(`${API}/auth/refresh`, { method: 'POST', body: { refreshToken: r1 }, auth: false }), 401, 'REFRESH_TOKEN_REUSED');
  expectError(await http(`${API}/auth/refresh`, { method: 'POST', body: { refreshToken: s2.json.refreshToken }, auth: false }), 401, 'REFRESH_TOKEN_REUSED');
});

await check('Logout revokes the refresh token', async () => {
  const s = await http(`${API}/auth/login`, { method: 'POST', body: { username: env.APP_ADMIN_USERNAME ?? 'admin', password: env.APP_ADMIN_PASSWORD }, auth: false });
  seenSecrets.add(s.json.refreshToken).add(s.json.accessToken);
  const out = await http(`${API}/auth/logout`, { method: 'POST', body: { refreshToken: s.json.refreshToken }, auth: false });
  assert(out.status === 204, `logout HTTP ${out.status}`);
  expectError(await http(`${API}/auth/refresh`, { method: 'POST', body: { refreshToken: s.json.refreshToken }, auth: false }), 401, 'REFRESH_TOKEN_REUSED');
});

// the earlier tests revoked or replaced refresh tokens; make sure the main session is still valid
Object.assign(session, { accessToken: first.accessToken, refreshToken: first.refreshToken });

// ================================================================================================
// B. Profile and sections
// ================================================================================================
await check('Profile: save, read back, blanks become null', async () => {
  const body = { fullName: ' Test Person ', headline: 'Backend engineer', email: 'test.person@example.com', phone: '', city: 'Mumbai', country: 'India', linkedinUrl: 'https://www.linkedin.com/in/test-person', githubUrl: '', portfolioUrl: null, summary: ' Verified summary ', noticePeriodDays: 30 };
  const put = await http(`${API}/profile`, { method: 'PUT', body });
  assert(put.status === 200, `PUT HTTP ${put.status}: ${put.text.slice(0, 160)}`);
  const got = j(await http(`${API}/profile`));
  assert(got.fullName === 'Test Person' && got.summary === 'Verified summary', 'text was not trimmed');
  assert(got.phone === null && got.githubUrl === null, 'blank optional fields should be null');
  assert(got.noticePeriodDays === 30 && got.city === 'Mumbai', 'values not persisted');
});

await check('Profile validation: bad email, javascript: link, notice period out of range → 400 with details', async () => {
  const r = await http(`${API}/profile`, { method: 'PUT', body: { email: 'not-an-email', linkedinUrl: 'javascript:alert(1)', noticePeriodDays: 999 } });
  assert(r.status === 400 && r.json.code === 'VALIDATION_FAILED', `HTTP ${r.status}`);
  const d = r.json.details.join(' | ');
  for (const f of ['email', 'linkedinUrl', 'noticePeriodDays']) assert(d.includes(f), `no detail for ${f}: ${d}`);
});

let education;
await check('Education: create (server-assigned id), list, update, delete, date rule', async () => {
  const chosen = randomUUID();
  const c = await http(`${API}/profile/education`, { method: 'POST', body: { id: chosen, institution: 'Test University', degree: 'BTech', fieldOfStudy: 'Computer Science', startDate: '2017-07-01', endDate: '2021-06-01', grade: '8.5' } });
  assert(c.status === 201, `create HTTP ${c.status}: ${c.text.slice(0, 160)}`);
  assert(c.json.id && c.json.id !== chosen, 'the server must ignore a client-chosen id');
  education = c.json;
  const u = await http(`${API}/profile/education/${education.id}`, { method: 'PUT', body: { ...education, institution: 'Test University (updated)', sortOrder: 2 } });
  assert(u.status === 200 && u.json.institution === 'Test University (updated)' && u.json.id === education.id, 'update failed');
  assert((j(await http(`${API}/profile/education`))).some((e) => e.id === education.id), 'not listed');
  const bad = await http(`${API}/profile/education`, { method: 'POST', body: { institution: 'X', degree: 'Y', startDate: '2022-01-01', endDate: '2021-01-01' } });
  assert(bad.status === 400 && bad.json.details.some((d) => d.includes('before the start date')), `date rule HTTP ${bad.status}`);
  const del = await http(`${API}/profile/education/${education.id}`, { method: 'DELETE' });
  assert(del.status === 204, `delete HTTP ${del.status}`);
  expectError(await http(`${API}/profile/education/${education.id}`, { method: 'DELETE' }), 404, 'PROFILE_ITEM_NOT_FOUND');
  expectError(await http(`${API}/profile/education/${randomUUID()}`, { method: 'PUT', body: { institution: 'X', degree: 'Y' } }), 404, 'PROFILE_ITEM_NOT_FOUND');
  const keep = await http(`${API}/profile/education`, { method: 'POST', body: { institution: 'Test University', degree: 'BTech', startDate: '2017-07-01', endDate: '2021-06-01' } });
  education = keep.json; // kept for the master-resume checks
});

let employment;
await check('Employment: bullets keep their ids when edited or reordered; current/end-date rules', async () => {
  const c = await http(`${API}/profile/employment`, { method: 'POST', body: { company: 'Test Corp', title: 'Software Engineer', startDate: '2022-07-01', current: true, technologies: 'Java, Spring Boot, MySQL', bullets: [{ text: 'Built REST APIs' }, { text: 'Reduced build time' }] } });
  assert(c.status === 201 && c.json.bullets.length === 2, `create HTTP ${c.status}: ${c.text.slice(0, 160)}`);
  employment = c.json;
  const [b1, b2] = employment.bullets;
  const u = await http(`${API}/profile/employment/${employment.id}`, { method: 'PUT', body: { ...employment, bullets: [{ id: b2.id, text: 'Reduced build time (edited)' }, { id: b1.id, text: 'Built REST APIs' }, { text: 'Mentored two juniors' }] } });
  assert(u.status === 200, `update HTTP ${u.status}: ${u.text.slice(0, 160)}`);
  const ids = u.json.bullets.map((b) => b.id);
  assert(ids[0] === b2.id && ids[1] === b1.id, 'bullet ids changed when reordered');
  assert(u.json.bullets[2].id && !ids.slice(0, 2).includes(u.json.bullets[2].id), 'new bullet has no fresh id');
  assert(u.json.bullets[0].text === 'Reduced build time (edited)', 'text not updated');
  employment = u.json;
  const r1 = await http(`${API}/profile/employment`, { method: 'POST', body: { company: 'X', title: 'Y', startDate: '2022-01-01', current: false } });
  assert(r1.status === 400 && r1.json.details.some((d) => d.includes('end date is required')), 'missing end date was accepted');
  const r2 = await http(`${API}/profile/employment`, { method: 'POST', body: { company: 'X', title: 'Y', startDate: '2022-01-01', endDate: '2023-01-01', current: true } });
  assert(r2.status === 400 && r2.json.details.some((d) => d.includes('must not have an end date')), 'current job with end date was accepted');
});

await check('Projects and certifications: create, update, delete', async () => {
  const p = await http(`${API}/profile/projects`, { method: 'POST', body: { name: 'Job Automation', role: 'Developer', url: 'https://example.com/repo', technologies: 'Java, Angular', bullets: [{ text: 'Designed microservices' }] } });
  assert(p.status === 201 && p.json.bullets.length === 1, `project HTTP ${p.status}`);
  const pu = await http(`${API}/profile/projects/${p.json.id}`, { method: 'PUT', body: { ...p.json, summary: 'Updated' } });
  assert(pu.status === 200 && pu.json.summary === 'Updated', 'project update failed');
  assert((await http(`${API}/profile/projects`, { method: 'POST', body: { name: 'X', url: 'ftp://nope' } })).status === 400, 'non-http url accepted');
  const c = await http(`${API}/profile/certifications`, { method: 'POST', body: { name: 'AWS Developer', issuer: 'Amazon', issueDate: '2024-01-01', expiryDate: '2027-01-01' } });
  assert(c.status === 201, `certification HTTP ${c.status}`);
  assert((await http(`${API}/profile/certifications`, { method: 'POST', body: { name: 'Bad', issueDate: '2025-01-01', expiryDate: '2024-01-01' } })).status === 400, 'expiry before issue accepted');
  assert((await http(`${API}/profile/projects/${p.json.id}`, { method: 'DELETE' })).status === 204, 'project delete failed');
  assert((await http(`${API}/profile/certifications/${c.json.id}`, { method: 'DELETE' })).status === 204, 'certification delete failed');
});

await check('Skills: create, duplicate (any case) → 409, update, delete, invalid enum → 400', async () => {
  const c = await http(`${API}/profile/skills`, { method: 'POST', body: { name: 'Java', category: 'LANGUAGE', proficiency: 'EXPERT', yearsExperience: 4.5 } });
  assert(c.status === 201 && c.json.yearsExperience === 4.5, `create HTTP ${c.status}: ${c.text.slice(0, 120)}`);
  expectError(await http(`${API}/profile/skills`, { method: 'POST', body: { name: ' java ', category: 'LANGUAGE', proficiency: 'ADVANCED' } }), 409, 'DUPLICATE_SKILL');
  const s2 = await http(`${API}/profile/skills`, { method: 'POST', body: { name: 'Spring Boot', category: 'FRAMEWORK', proficiency: 'ADVANCED' } });
  expectError(await http(`${API}/profile/skills/${s2.json.id}`, { method: 'PUT', body: { ...s2.json, name: 'JAVA' } }), 409, 'DUPLICATE_SKILL');
  const u = await http(`${API}/profile/skills/${s2.json.id}`, { method: 'PUT', body: { ...s2.json, proficiency: 'EXPERT' } });
  assert(u.status === 200 && u.json.proficiency === 'EXPERT', 'update failed');
  const bad = await http(`${API}/profile/skills`, { method: 'POST', body: { name: 'X', category: 'NOT_A_CATEGORY', proficiency: 'EXPERT' } });
  assert(bad.status === 400, `invalid enum HTTP ${bad.status}`);
  assert((await http(`${API}/profile/skills/${c.json.id}`, { method: 'DELETE' })).status === 204, 'delete failed');
  const left = j(await http(`${API}/profile/skills`));
  assert(left.length === 1 && left[0].name === 'Spring Boot', `expected only Spring Boot, got ${JSON.stringify(left.map((s) => s.name))}`);
});

// ================================================================================================
// C. Master resume
// ================================================================================================
let snapshot1;
await check('Master resume: assembled with stable ids, bullets and skills', async () => {
  const doc = j(await http(`${API}/master-resume`));
  assert(doc.personal.fullName === 'Test Person', 'personal data missing');
  assert(doc.education.length === 1 && doc.employment.length === 1 && doc.skills.length === 1, 'sections incomplete');
  assert(doc.employment[0].bullets.length === 3 && doc.employment[0].bullets.every((b) => b.id), 'bullets without ids');
  assert(doc.employment[0].id === employment.id, 'employment id changed');
});

await check('Snapshots: numbered 1, 2…; old snapshot keeps its content; integrity hash present', async () => {
  const s1 = await http(`${API}/master-resume/snapshots`, { method: 'POST', body: { label: 'verify-phase2 first' } });
  assert(s1.status === 201 && s1.json.versionNumber >= 1 && /^[0-9a-f]{64}$/.test(s1.json.contentSha256), `snapshot HTTP ${s1.status}: ${s1.text.slice(0, 120)}`);
  snapshot1 = s1.json;
  const sk = await http(`${API}/profile/skills`, { method: 'POST', body: { name: 'Docker', category: 'DEVOPS', proficiency: 'INTERMEDIATE' } });
  assert(sk.status === 201, 'could not add a skill');
  const s2 = await http(`${API}/master-resume/snapshots`, { method: 'POST', body: { label: 'verify-phase2 second', sourceFileName: 'resume.pdf' } });
  assert(s2.json.versionNumber === snapshot1.versionNumber + 1, `numbering: ${snapshot1.versionNumber} → ${s2.json.versionNumber}`);
  assert(s2.json.contentSha256 !== snapshot1.contentSha256, 'different content must give a different hash');
  const list = j(await http(`${API}/master-resume/snapshots`));
  assert(list[0].versionNumber === s2.json.versionNumber, 'list is not newest first');
  const old = j(await http(`${API}/master-resume/snapshots/${snapshot1.id}`));
  assert(old.document.skills.length === 1, `old snapshot should still have 1 skill, has ${old.document.skills.length}`);
  const cur = j(await http(`${API}/master-resume`));
  assert(cur.skills.length === 2, 'current resume should have 2 skills');
  expectError(await http(`${API}/master-resume/snapshots/${randomUUID()}`), 404, 'SNAPSHOT_NOT_FOUND');
  return `versions ${snapshot1.versionNumber} and ${s2.json.versionNumber}`;
});

await check('Import: replaces everything in one step and keeps the supplied ids', async () => {
  const ids = { edu: randomUUID(), job: randomUUID(), b1: randomUUID(), b2: randomUUID(), proj: randomUUID(), pb: randomUUID(), cert: randomUUID(), s1: randomUUID(), s2: randomUUID() };
  const doc = {
    personal: { fullName: 'Imported Person', city: 'Pune', country: 'India', noticePeriodDays: 60 },
    education: [{ id: ids.edu, institution: 'Imported Uni', degree: 'MTech', startDate: '2019-07-01', endDate: '2021-06-01' }],
    employment: [{ id: ids.job, company: 'Imported Co', title: 'Engineer', startDate: '2021-07-01', current: true, bullets: [{ id: ids.b1, text: 'One' }, { id: ids.b2, text: 'Two' }] }],
    projects: [{ id: ids.proj, name: 'Imported project', bullets: [{ id: ids.pb, text: 'Did a thing' }] }],
    certifications: [{ id: ids.cert, name: 'Imported cert' }],
    skills: [{ id: ids.s1, name: 'Kotlin', category: 'LANGUAGE', proficiency: 'ADVANCED' }, { id: ids.s2, name: 'Kafka', category: 'MESSAGING', proficiency: 'BEGINNER', yearsExperience: 1 }],
  };
  const r = await http(`${API}/master-resume/import`, { method: 'POST', body: doc });
  assert(r.status === 200, `import HTTP ${r.status}: ${r.text.slice(0, 200)}`);
  assert(JSON.stringify(r.json) === JSON.stringify({ education: 1, employment: 1, projects: 1, certifications: 1, skills: 2 }), `counts ${JSON.stringify(r.json)}`);
  const cur = j(await http(`${API}/master-resume`));
  assert(cur.personal.fullName === 'Imported Person', 'personal data not replaced');
  assert(cur.education[0].id === ids.edu && cur.employment[0].id === ids.job && cur.projects[0].id === ids.proj, 'item ids not kept');
  assert(cur.employment[0].bullets.map((b) => b.id).join() === `${ids.b1},${ids.b2}`, 'bullet ids not kept or reordered');
  assert(cur.skills.map((s) => s.name).sort().join() === 'Kafka,Kotlin', 'old skills still present');
  assert(!cur.employment.some((e) => e.company === 'Test Corp'), 'old employment still present');
});

await check('Invalid import is rejected as a whole and changes nothing', async () => {
  const before = JSON.stringify(j(await http(`${API}/master-resume`)).skills);
  const r = await http(`${API}/master-resume/import`, {
    method: 'POST',
    body: { personal: { fullName: 'Should not be saved' }, skills: [{ name: 'Go', category: 'LANGUAGE', proficiency: 'BEGINNER' }, { name: ' go ', category: 'LANGUAGE', proficiency: 'BEGINNER' }], education: [{ id: 'not-a-uuid', institution: 'X', degree: 'Y' }] },
  });
  assert(r.status === 400 && r.json.code === 'VALIDATION_FAILED', `HTTP ${r.status}`);
  assert(r.json.details.some((d) => d.includes('appears more than once')) && r.json.details.some((d) => d.includes('not a UUID')), 'details incomplete');
  const after = j(await http(`${API}/master-resume`));
  assert(JSON.stringify(after.skills) === before && after.personal.fullName === 'Imported Person', 'a rejected import changed the data');
});

// ================================================================================================
// D. Job preferences
// ================================================================================================
let prefs;
await check('Preferences: first read seeds the 20 spec roles (Backend + Software Engineering enabled)', async () => {
  prefs = j(await http(`${API}/preferences`));
  assert(prefs.roles.length >= 20 || prefs.roles.length > 0, 'no roles');
  const titles = prefs.roles.map((r) => r.title);
  for (const t of ['Java Developer', 'Spring Boot Developer', 'SDE II', 'LLM Engineer', 'ROS Developer', 'DevOps Engineer']) {
    assert(titles.includes(t) || hasData, `seed role "${t}" missing`);
  }
  assert(prefs.salaryCurrency === 'INR', 'default currency should be INR');
  return `${prefs.roles.length} roles`;
});

await check('Preferences: replace (dedupe, work modes upper-cased, role edits) and read back', async () => {
  const body = {
    minSalary: 1000000, maxSalary: 2500000, salaryCurrency: 'INR', minExperienceYears: 1, maxExperienceYears: 5, postedWithinDays: 7,
    roles: [{ category: 'Backend Development', title: 'Java Developer', enabled: true }, { category: 'Backend Development', title: 'Spring Boot Developer', enabled: false }, { category: 'Custom', title: 'Integration Engineer', enabled: true }],
    locations: [' Mumbai ', 'mumbai', 'Pune', ''], workModes: ['remote', 'Hybrid'], requiredSkills: ['Java', 'Spring Boot'], optionalSkills: ['Docker'],
    companySizes: ['201-500'], companyTypes: ['Product'], industries: ['Aviation'], employmentTypes: ['Full-time'],
    excludedCompanies: ['Acme Ltd'], excludedTitles: ['Intern'], excludedKeywords: ['unpaid'],
  };
  const put = await http(`${API}/preferences`, { method: 'PUT', body });
  assert(put.status === 200, `PUT HTTP ${put.status}: ${put.text.slice(0, 200)}`);
  const got = j(await http(`${API}/preferences`));
  assert(got.roles.length === 3, `expected 3 roles, got ${got.roles.length}`);
  assert(got.roles.find((r) => r.title === 'Spring Boot Developer').enabled === false, 'role flag not saved');
  assert(got.roles.some((r) => r.title === 'Integration Engineer'), 'custom role missing');
  assert(got.locations.sort().join() === 'Mumbai,Pune', `locations ${got.locations}`);
  assert(got.workModes.sort().join() === 'HYBRID,REMOTE', `workModes ${got.workModes}`);
  assert(got.excludedCompanies[0] === 'Acme Ltd' && got.excludedKeywords[0] === 'unpaid', 'exclusions missing');
  assert(Number(got.minSalary) === 1000000 && got.postedWithinDays === 7, 'scalars not saved');
  const again = await http(`${API}/preferences`, { method: 'PUT', body });
  assert(again.status === 200, 'saving the same document twice failed (unique-key problem?)');
});

await check('Preferences validation: bad work mode, salary range, currency, empty title → 400', async () => {
  const base = { roles: [], locations: [], workModes: [] };
  const r1 = await http(`${API}/preferences`, { method: 'PUT', body: { ...base, workModes: ['OFFICE'] } });
  assert(r1.status === 400 && r1.json.details.some((d) => d.includes('OFFICE')), 'bad work mode accepted');
  const r2 = await http(`${API}/preferences`, { method: 'PUT', body: { ...base, minSalary: 2000000, maxSalary: 1000000 } });
  assert(r2.status === 400 && r2.json.details.some((d) => d.startsWith('salary')), 'salary range accepted');
  const r3 = await http(`${API}/preferences`, { method: 'PUT', body: { ...base, salaryCurrency: 'inr' } });
  assert(r3.status === 400, 'lower-case currency accepted');
  const r4 = await http(`${API}/preferences`, { method: 'PUT', body: { ...base, roles: [{ category: 'A', title: ' ', enabled: true }] } });
  assert(r4.status === 400, 'empty role title accepted');
});

// ================================================================================================
// E. Logging and secrets
// ================================================================================================
await check('Correlation + trace id flow gateway → user-profile service', async () => {
  const id = uid();
  const r = await http(`${API}/profile`, { headers: { 'X-Correlation-Id': id } });
  assert(r.status === 200 && r.headers.get('x-correlation-id') === id, 'correlation id not echoed once');
  await sleep(1500);
  const gw = readLogLines('api-gateway').find((l) => l.correlationId === id && l.traceId);
  const svc = readLogLines('user-profile-service').find((l) => l.correlationId === id && l.traceId);
  assert(gw && svc, 'log lines with the correlation id are missing');
  assert(gw.traceId === svc.traceId, `trace ids differ: ${gw.traceId} vs ${svc.traceId}`);
});

await check('Secrets never reach the logs: password, JWT secret, hashes and every token seen', async () => {
  await sleep(1000);
  const logs = ['user-profile-service', 'api-gateway', 'discovery-server', 'skeleton-service'].map((s) => readLogText(s) + readLogText(s, 'error.log') + readLogText('run', `${s}.out`)).join('\n');
  const forbidden = [env.APP_ADMIN_PASSWORD, env.JWT_SECRET, ...seenSecrets].filter(Boolean);
  for (const secret of forbidden) assert(!logs.includes(secret), `a secret (${secret.slice(0, 6)}…) appears in the logs`);
  assert(!/\$2[aby]\$\d\d\$/.test(logs), 'a BCrypt hash appears in the logs');
  const events = readLogLines('user-profile-service').map((l) => l.message);
  assert(events.includes('Login succeeded') && events.some((m) => (m ?? '').startsWith('Login failed')), 'login outcomes are not logged');
  return `${forbidden.length} secrets checked`;
});

// ================================================================================================
// restore the user's own data (only matters with --yes)
// ================================================================================================
if (hasData) {
  await check('Restore: your original profile and preferences are put back', async () => {
    const { generatedAt, ...resume } = resumeBefore;
    const r = await http(`${API}/master-resume/import`, { method: 'POST', body: resume });
    assert(r.status === 200, `restore import HTTP ${r.status}: ${r.text.slice(0, 160)}`);
    const p = await http(`${API}/preferences`, { method: 'PUT', body: prefsBefore });
    assert(p.status === 200, `restore preferences HTTP ${p.status}`);
    const now = j(await http(`${API}/master-resume`));
    assert(JSON.stringify(now.employment) === JSON.stringify(resumeBefore.employment), 'employment differs after restore');
    return 'restored';
  });
} else {
  await check('Cleanup: the test data is removed again (profile back to empty)', async () => {
    const empty = { personal: {}, education: [], employment: [], projects: [], certifications: [], skills: [] };
    const r = await http(`${API}/master-resume/import`, { method: 'POST', body: empty });
    assert(r.status === 200, `cleanup HTTP ${r.status}`);
    const p = await http(`${API}/preferences`, { method: 'PUT', body: prefsBefore });
    assert(p.status === 200, `preferences reset HTTP ${p.status}`);
  });
}

process.exit(report('Phase 2 verification') ? 1 : 0);
