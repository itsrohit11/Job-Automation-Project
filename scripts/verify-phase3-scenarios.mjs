#!/usr/bin/env node
/**
 * Phase 3 scenario tests with a FAKE job-board server: the edge cases that real boards cannot produce on demand
 * (a job changes, disappears, comes back, is re-posted; a board is down or empty; filters reject jobs for each reason).
 *
 * Needs job-discovery-service to read its boards from this script's fake server. Start the services like this first:
 *
 *   Linux/macOS/Git Bash:  APP_SOURCES_GREENHOUSE_BASE=http://127.0.0.1:9911/gh/ APP_SOURCES_LEVER_BASE=http://127.0.0.1:9911/lv/ \
 *                          APP_DISCOVERY_DETAIL_DELAY=0ms SKIP_SKELETON=1 ./scripts/start-services.sh
 *   PowerShell:            $env:APP_SOURCES_GREENHOUSE_BASE='http://127.0.0.1:9911/gh/'; $env:APP_SOURCES_LEVER_BASE='http://127.0.0.1:9911/lv/'
 *                          $env:APP_DISCOVERY_DETAIL_DELAY='0ms'; .\scripts\start-services.ps1 -SkipSkeleton
 *
 * Then:  node scripts/verify-phase3-scenarios.mjs [--yes]      (--yes: same data protection as verify-phase3.mjs)
 * Afterwards restart the services WITHOUT those variables to read the real boards again.
 */
import http2 from 'node:http';
import { assert, check, http, login, rabbit, report, waitFor } from './lib/verify-common.mjs';
import {
  API, NAME_PREFIX, addCompany, j, jobsOf, protectUserData, quietWatchlist, removeTestCompanies, restore, runDiscovery, setPreferences, sourceOf,
} from './lib/phase3-helpers.mjs';

const PORT = Number(process.env.FAKE_BOARD_PORT ?? 9911);
const day = 86400000;
const iso = (ms) => new Date(ms).toISOString();
const escapeHtml = (h) => h.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');

// ---- the fake boards ------------------------------------------------------------------------------------
const board = {
  mode: 'ok', // ok | down | empty
  jobs: [],   // Greenhouse jobs
  detailHits: 0,
  detailFail: {}, // id -> HTTP status
  lever: [],
};

const ghJob = (id, title, location, html, { updated = Date.now() - day, published = Date.now() - 2 * day } = {}) => ({ id, title, location, html, updated, published });

const server = http2.createServer((req, res) => {
  const url = new URL(req.url, `http://127.0.0.1:${PORT}`);
  const send = (status, body) => { res.writeHead(status, { 'Content-Type': 'application/json' }); res.end(typeof body === 'string' ? body : JSON.stringify(body)); };
  const gh = url.pathname.match(/^\/gh\/fakeco\/jobs(?:\/(\d+))?$/);
  const lv = url.pathname.match(/^\/lv\/fakelv$/);
  if (gh) {
    if (board.mode === 'down') return send(500, { error: 'boom' });
    if (!gh[1]) {
      if (board.mode === 'empty') return send(200, { jobs: [], meta: { total: 0 } });
      return send(200, { jobs: board.jobs.map((x) => ({ id: x.id, title: x.title, updated_at: iso(x.updated), location: { name: x.location }, absolute_url: `https://example.test/fakeco/${x.id}` })), meta: { total: board.jobs.length } });
    }
    board.detailHits++;
    const id = Number(gh[1]);
    if (board.detailFail[id]) return send(board.detailFail[id], { error: 'nope' });
    const x = board.jobs.find((q) => q.id === id);
    if (!x) return send(404, { error: 'not found' });
    return send(200, { id, title: x.title, first_published: iso(x.published), departments: [{ id: 1, name: 'Engineering' }], content: escapeHtml(x.html) });
  }
  if (lv) {
    if (board.mode === 'down') return send(503, {});
    return send(200, board.lever);
  }
  return send(404, { error: 'unknown path' });
});
await new Promise((resolve) => server.listen(PORT, '127.0.0.1', resolve));

const allowData = process.argv.includes('--yes');
await login();
const backup = await protectUserData({ allowData });
await quietWatchlist(backup);

let company;
const stored = async (status = 'ALL') => (await jobsOf(company.id, status)).items;
const byTitle = (items, title) => items.find((x) => x.title === title);
// company-intelligence has no consumer yet; ai-analysis does (Phase 4), so its queue stays empty while that service runs.
const queueDepth = async () => (await rabbit('/queues/%2F/company-intelligence.job-discovered')).json?.messages ?? 0;

const JAVA = '<h2>About</h2><p>You will build <b>Java</b> services with Spring Boot.</p><ul><li>MySQL</li><li>Kafka</li></ul>';

try {
  await check('Setup: the service reads the fake board (otherwise it was not started with the test settings, see the header of this file)', async () => {
    board.jobs = [ghJob(101, 'Software Engineer, Payments', 'Mumbai, India', JAVA)];
    const r = await http(`${API}/watchlist`, { method: 'POST', body: { name: NAME_PREFIX + 'FakeCo', sourceType: 'GREENHOUSE', boardToken: 'fakeco' } });
    assert(r.status === 201, `adding the fake board returned HTTP ${r.status} ${r.json?.code ?? ''}: the service is probably reading the real Greenhouse. See the start instructions at the top of this script.`);
    company = r.json;
    assert(company.lastJobCount === 1, `the fake board has 1 job, the service saw ${company.lastJobCount}`);
  });

  // ---- S1 ---------------------------------------------------------------------------------------------------
  let q0;
  await check('S1 new jobs: only the chosen role is kept, the rest is counted by reason, text is plain, work mode is read', async () => {
    board.jobs = [
      ghJob(101, 'Software Engineer, Payments', 'Mumbai, India', JAVA),
      ghJob(102, 'Senior Software Engineer', 'Pune, India', '<p>Kotlin and Spring.</p>'),
      ghJob(103, 'Software Engineering Manager', 'Mumbai, India', '<p>Lead a team.</p>'),
      ghJob(104, 'Account Executive', 'London', '<p>Sell things.</p>'),
      ghJob(105, 'Software Engineer (Contract)', 'Remote - India', '<p>Java.</p><script>alert(1)</script><img src=x onerror=alert(2)>'),
    ];
    assert((await setPreferences()).status === 200, 'could not set preferences');
    q0 = await queueDepth();
    const d = await runDiscovery(60000);
    assert(d.run.status === 'SUCCEEDED', `run ${d.run.status}: ${d.run.message}`);
    const s = sourceOf(d, NAME_PREFIX + 'FakeCo');
    assert(s.fetched === 5 && s.matched === 3 && s.newJobs === 3 && s.updatedJobs === 0 && s.closedJobs === 0, JSON.stringify(s));
    assert(JSON.parse(s.rejected).ROLE === 2 && Object.keys(JSON.parse(s.rejected)).length === 1, `rejected ${s.rejected}`);
    const items = await stored();
    assert(items.length === 3, `stored ${items.length}`);
    assert(byTitle(items, 'Software Engineer (Contract)').workMode === 'REMOTE', 'work mode not read from "Remote - India"');
    const detail = j(await http(`${API}/jobs/${byTitle(items, 'Software Engineer (Contract)').id}`));
    assert(!/[<>]/.test(detail.description), `markup survived in the description: ${detail.description}`);
    const d101 = j(await http(`${API}/jobs/${byTitle(items, 'Software Engineer, Payments').id}`));
    assert(d101.description.includes('You will build Java services with Spring Boot.') && d101.description.includes('• MySQL'), `description: ${d101.description}`);
    assert(d101.job.department === 'Engineering' && d101.job.postedAt, 'department or posted date missing');
    const grew = await waitFor('3 events', async () => ({ done: (await queueDepth()) - q0 >= 3, value: (await queueDepth()) - q0 }), 20000);
    assert(grew === 3, `${grew} JobDiscovered events for 3 new jobs`);
  });

  // ---- S2 ---------------------------------------------------------------------------------------------------
  await check('S2 unchanged board: nothing new, nothing updated, and no description is read again', async () => {
    board.detailHits = 0;
    const d = await runDiscovery(60000);
    const s = sourceOf(d, NAME_PREFIX + 'FakeCo');
    assert(s.newJobs === 0 && s.updatedJobs === 0 && s.closedJobs === 0 && s.matched === 3, JSON.stringify(s));
    assert(board.detailHits === 0, `${board.detailHits} description requests for unchanged jobs`);
  });

  // ---- S3 ---------------------------------------------------------------------------------------------------
  await check('S3 a job changes: only that job is read again and updated (its id and first-seen date stay)', async () => {
    const before = byTitle(await stored(), 'Software Engineer, Payments');
    board.jobs.find((x) => x.id === 101).updated = Date.now();
    board.jobs.find((x) => x.id === 101).html = '<p>New text: Java and Go.</p>';
    board.detailHits = 0;
    const d = await runDiscovery(60000);
    const s = sourceOf(d, NAME_PREFIX + 'FakeCo');
    assert(s.updatedJobs === 1 && s.newJobs === 0, JSON.stringify(s));
    assert(board.detailHits === 1, `${board.detailHits} description requests (expected 1)`);
    const after = j(await http(`${API}/jobs/${before.id}`));
    assert(after.description === 'New text: Java and Go.' && after.job.id === before.id && after.job.firstSeenAt === before.firstSeenAt, 'job was not updated in place');
  });

  // ---- S4 ---------------------------------------------------------------------------------------------------
  await check('S4 a job disappears: it is closed (kept for history); when it comes back it is open again without a new event', async () => {
    const gone = board.jobs.find((x) => x.id === 102);
    board.jobs = board.jobs.filter((x) => x.id !== 102);
    let d = await runDiscovery(60000);
    assert(sourceOf(d, NAME_PREFIX + 'FakeCo').closedJobs === 1, JSON.stringify(sourceOf(d, NAME_PREFIX + 'FakeCo')));
    const closed = (await jobsOf(company.id, 'CLOSED')).items;
    assert(closed.length === 1 && closed[0].title === 'Senior Software Engineer', 'closed list wrong');
    assert((await jobsOf(company.id, 'ACTIVE')).items.length === 2, 'the active list still contains the closed job');
    const q1 = await queueDepth();
    board.jobs.push(gone);
    d = await runDiscovery(60000);
    const s = sourceOf(d, NAME_PREFIX + 'FakeCo');
    assert(s.newJobs === 0 && s.updatedJobs === 1, `reopen counted as ${JSON.stringify(s)}`);
    assert((await jobsOf(company.id, 'CLOSED')).items.length === 0, 'the job is still closed');
    assert((await queueDepth()) === q1, 'reopening a job must not publish a new JobDiscovered event');
  });

  // ---- S5 ---------------------------------------------------------------------------------------------------
  await check('S5 the same job re-posted under a new id is NOT stored twice (same company, title and place)', async () => {
    board.jobs.push(ghJob(201, 'Software Engineer, Payments', 'Mumbai, India', JAVA));
    const d = await runDiscovery(60000);
    const s = sourceOf(d, NAME_PREFIX + 'FakeCo');
    assert(s.newJobs === 0, `the re-post created ${s.newJobs} new job(s)`);
    const items = await stored();
    assert(items.length === 3, `${items.length} jobs stored (expected 3)`);
    const detail = j(await http(`${API}/jobs/${byTitle(items, 'Software Engineer, Payments').id}`));
    assert(detail.listings.length === 2, `the job has ${detail.listings.length} listings (expected 2: both postings)`);
    // and it stays stable: the next run changes nothing
    const again = sourceOf(await runDiscovery(60000), NAME_PREFIX + 'FakeCo');
    assert(again.newJobs === 0 && again.updatedJobs === 0 && again.closedJobs === 0, `next run: ${JSON.stringify(again)}`);
  });

  // ---- S6 ---------------------------------------------------------------------------------------------------
  await check('S6 board is down: the run fails visibly, stored jobs are left alone (not closed), and it recovers by itself', async () => {
    board.mode = 'down';
    let d = await runDiscovery(60000);
    const s = sourceOf(d, NAME_PREFIX + 'FakeCo');
    assert(d.run.status === 'FAILED' && s.status === 'FAILED' && /HTTP 500/.test(s.message), `${d.run.status} / ${JSON.stringify(s)}`);
    assert((await jobsOf(company.id, 'CLOSED')).items.length === 0, 'an outage closed stored jobs');
    const w = j(await http(`${API}/watchlist`)).find((c) => c.id === company.id);
    assert(w.lastStatus === 'FAILED' && w.lastError, `watchlist entry: ${JSON.stringify(w)}`);
    board.mode = 'ok';
    d = await runDiscovery(60000);
    assert(d.run.status === 'SUCCEEDED', `after the outage: ${d.run.status}`);
    assert(j(await http(`${API}/watchlist`)).find((c) => c.id === company.id).lastStatus === 'OK', 'status not back to OK');
  });

  // ---- S7 ---------------------------------------------------------------------------------------------------
  await check('S7 board answers with an empty list: suspicious, so nothing is closed', async () => {
    board.mode = 'empty';
    const d = await runDiscovery(60000);
    const s = sourceOf(d, NAME_PREFIX + 'FakeCo');
    assert(d.run.status === 'SUCCEEDED' && s.fetched === 0 && s.closedJobs === 0, JSON.stringify(s));
    assert((await jobsOf(company.id, 'ACTIVE')).items.length === 3, 'an empty answer closed stored jobs');
    board.mode = 'ok';
  });

  // ---- S8 ---------------------------------------------------------------------------------------------------
  await check('S8 every filter rejects for its own reason and the reasons are counted', async () => {
    board.jobs = [
      ghJob(101, 'Software Engineer, Payments', 'Mumbai, India', JAVA),                                           // kept (already stored)
      ghJob(103, 'Software Engineering Manager', 'Mumbai, India', '<p>Lead.</p>'),                                 // ROLE
      ghJob(104, 'Account Executive', 'Mumbai', '<p>Sell.</p>'),                                                    // ROLE
      ghJob(102, 'Senior Software Engineer', 'Pune, India', '<p>Java.</p>'),                                       // LOCATION
      ghJob(105, 'Software Engineer (Contract)', 'Remote - India', '<p>Java.</p>'),                                // LOCATION
      ghJob(106, 'Software Engineer, Data', 'Mumbai', '<p>Python and Spark only.</p>'),                            // MISSING_SKILL
      ghJob(107, 'Software Engineer, Infra', 'Mumbai', '<p>Java. This is an unpaid internship.</p>'),              // EXCLUDED_KEYWORD
      ghJob(108, 'Software Engineer, Legacy', 'Mumbai', '<p>Java.</p>', { updated: Date.now() - 90 * day, published: Date.now() - 90 * day }), // TOO_OLD (list date)
      ghJob(109, 'Software Engineer, Fresh', 'Mumbai', '<p>Java.</p>', { updated: Date.now() - day, published: Date.now() - 60 * day }),       // TOO_OLD (publication date, known only after the description)
      ghJob(110, 'Software Engineer Intern', 'Mumbai', '<p>Java.</p>'),                                            // EXCLUDED_TITLE
      ghJob(111, 'Software Engineer, Hybrid Onsite', 'Mumbai', '<p>Java.</p>'),                                    // kept: work mode unknown is never a reason to drop
    ];
    const prefs = await setPreferences({ locations: ['Mumbai'], requiredSkills: ['Java'], excludedKeywords: ['unpaid'], excludedTitles: ['Intern'], postedWithinDays: 30, workModes: ['HYBRID', 'ONSITE'] });
    assert(prefs.status === 200, `preferences: HTTP ${prefs.status} ${prefs.text.slice(0, 120)}`);
    const d = await runDiscovery(60000);
    const s = sourceOf(d, NAME_PREFIX + 'FakeCo');
    const rejected = JSON.parse(s.rejected);
    assert(JSON.stringify(rejected, Object.keys(rejected).sort()) === JSON.stringify({ EXCLUDED_KEYWORD: 1, EXCLUDED_TITLE: 1, LOCATION: 2, MISSING_SKILL: 1, ROLE: 2, TOO_OLD: 2 }), `rejected: ${s.rejected}`);
    assert(s.matched === 2 && s.newJobs === 1, `matched ${s.matched}, new ${s.newJobs} (101 is unchanged, 111 is new)`);
    assert(byTitle(await stored('ACTIVE'), 'Software Engineer, Hybrid Onsite'), 'the job of unknown work mode was dropped');
    const skills = byTitle(await stored('ACTIVE'), 'Software Engineer, Payments').matchedSkills;
    assert(skills.length === 1 && skills[0] === 'Java', `matched skills ${JSON.stringify(skills)}`);
  });

  // ---- S9 ---------------------------------------------------------------------------------------------------
  await check('S9 one description cannot be read (404): that job is skipped; a server error (500): the company fails and nothing of it is saved', async () => {
    await setPreferences();
    board.jobs = [ghJob(301, 'Software Engineer, A', 'Mumbai', '<p>a</p>'), ghJob(302, 'Software Engineer, B', 'Mumbai', '<p>b</p>')];
    board.detailFail = { 301: 404 };
    let d = await runDiscovery(60000);
    let s = sourceOf(d, NAME_PREFIX + 'FakeCo');
    assert(d.run.status === 'SUCCEEDED' && s.newJobs === 1, `404 case: ${d.run.status} ${JSON.stringify(s)}`);
    assert(!byTitle(await stored(), 'Software Engineer, A'), 'a job without a readable description was stored');
    board.detailFail = { 301: 500 };
    const before = (await stored()).length;
    d = await runDiscovery(60000);
    s = sourceOf(d, NAME_PREFIX + 'FakeCo');
    assert(d.run.status === 'FAILED' && s.status === 'FAILED', `500 case: ${d.run.status} ${JSON.stringify(s)}`);
    assert((await stored()).length === before, 'a failed company changed the stored jobs');
    board.detailFail = {};
  });

  // ---- S10 --------------------------------------------------------------------------------------------------
  await check('S10 Lever: description comes with the list, work mode comes from workplaceType, locations are joined', async () => {
    const r = await http(`${API}/watchlist`, { method: 'POST', body: { name: NAME_PREFIX + 'FakeLever', sourceType: 'LEVER', boardToken: 'fakelv' } });
    assert(r.status === 201, `adding the fake Lever board: HTTP ${r.status}`);
    board.lever = [
      { id: 'lv-1', text: 'Software Engineer, Platform', hostedUrl: 'https://example.test/lv-1', createdAt: Date.now() - day, workplaceType: 'hybrid', categories: { location: 'Mumbai', allLocations: ['Mumbai', 'Pune'], team: 'Platform', commitment: 'Full-time' }, descriptionPlain: 'Build services in Java.', lists: [{ text: 'Requirements', content: '<li>Spring Boot</li>' }], additionalPlain: '' },
      { id: 'lv-2', text: 'Recruiter', hostedUrl: 'https://example.test/lv-2', createdAt: Date.now(), workplaceType: 'remote', categories: { location: 'Remote' }, descriptionPlain: 'Hire.' },
    ];
    // only the Lever company for this run
    for (const c of j(await http(`${API}/watchlist`)).filter((x) => x.name === NAME_PREFIX + 'FakeCo')) await http(`${API}/watchlist/${c.id}`, { method: 'PUT', body: { name: c.name, enabled: false } });
    const d = await runDiscovery(60000);
    const s = sourceOf(d, NAME_PREFIX + 'FakeLever');
    assert(s.status === 'OK' && s.fetched === 2 && s.matched === 1 && s.newJobs === 1, JSON.stringify(s));
    const lv = j(await http(`${API}/watchlist`)).find((c) => c.name === NAME_PREFIX + 'FakeLever');
    const item = (await jobsOf(lv.id)).items[0];
    assert(item.workMode === 'HYBRID' && item.location === 'Mumbai; Pune' && item.employmentType === 'Full-time' && item.department === 'Platform', JSON.stringify(item));
    const detail = j(await http(`${API}/jobs/${item.id}`));
    assert(detail.description.includes('Build services in Java.') && detail.description.includes('Spring Boot'), `description: ${detail.description}`);
  });

} finally {
  await removeTestCompanies();
  await restore(backup);
  server.close();
}

await check('Cleanup: fake companies and their jobs are gone', async () => {
  assert(j(await http(`${API}/watchlist`)).filter((c) => c.name.startsWith(NAME_PREFIX)).length === 0, 'a test company is left');
  const after = j(await http(`${API}/jobs?status=ALL&size=1`)).totalItems;
  assert(after === backup.jobsBefore, `${after - backup.jobsBefore} job(s) of the test are left over`);
});

process.exit(report('Phase 3 scenario tests (fake boards)') ? 1 : 0);
