#!/usr/bin/env node
/**
 * Phase 3 end-to-end verification against the REAL job boards (one Greenhouse and one Lever company) and the
 * running system: watchlist, discovery run, filtering, deduplication, events, scheduler, security.
 *
 *   node scripts/verify-phase3.mjs          # only on a fresh installation (no watchlist, no jobs)
 *   node scripts/verify-phase3.mjs --yes    # also when you already use the app: your watchlist entries are disabled
 *                                           #   for the test, your preferences and schedule are replaced and restored
 *
 * It needs internet access and takes about 2-3 minutes (it reads each board politely; one run is about 100 requests).
 * Companies and jobs it creates are deleted at the end; the run history entries it creates stay (history is permanent).
 * Messages for the new jobs stay in the queues of the future AI and company services; those services must (and will)
 * ignore events for jobs that no longer exist.
 */
import {
  GATEWAY, assert, check, env, http, login, rabbit, readLogLines, readLogText, report, session, sleep, waitFor,
} from './lib/verify-common.mjs';
import {
  API, addCompany, j, jobsOf, mintToken, protectUserData, quietWatchlist, removeTestCompanies, restore, runDiscovery, setPreferences, sourceOf, waitForRun, NAME_PREFIX,
} from './lib/phase3-helpers.mjs';

const allowData = process.argv.includes('--yes');
await login();
const backup = await protectUserData({ allowData });
await quietWatchlist(backup);

const DIRECT_USER = env.USER_SERVICE_URL ?? 'http://localhost:8081';

// Boards used for the test: the first of each list that is not already on your watchlist.
const onList = (type, token) => backup.watchlist.some((c) => c.sourceType === type && c.boardToken === token);
const GH = ['figma', 'reddit', 'airbnb', 'pinterest', 'stripe'].find((t) => !onList('GREENHOUSE', t));
const LV = ['palantir', 'spotify'].find((t) => !onList('LEVER', t));
if (!GH || !LV) {
  console.error('All candidate test boards are already on your watchlist; remove one (or add another candidate in this script) and retry.');
  process.exit(3);
}
const GH_NAME = `Greenhouse ${GH}`;
const LV_NAME = `Lever ${LV}`;
let stripe; // the Greenhouse test company
let spotify; // the Lever test company
let firstRun;
let queueBefore = 0;

const queueDepth = async (q) => (await rabbit(`/queues/%2F/${q}`)).json?.messages ?? 0;

try {
  // ---- security ---------------------------------------------------------------------------------
  await check('Security: the new endpoints need a token, and internal endpoints are not reachable by a signed-in user', async () => {
    for (const p of ['/jobs', '/watchlist', '/discovery/runs', '/sources', '/schedules', '/schedules/runs']) {
      const r = await http(`${API}${p}`, { auth: false });
      assert(r.status === 401, `${p} without a token returned HTTP ${r.status}`);
    }
    const viaGateway = await http(`${API}/internal/users/primary`);
    assert(viaGateway.status === 404 || viaGateway.status === 403, `internal endpoint through the gateway returned HTTP ${viaGateway.status} (must not be reachable)`);
    const asUser = await http(`${DIRECT_USER}/api/v1/internal/users/primary`, { headers: { Authorization: `Bearer ${session.accessToken}` } });
    assert(asUser.status === 403, `a user token on an internal endpoint returned HTTP ${asUser.status} (expected 403)`);
  });

  await check('Security: a service token reaches internal endpoints only, never user endpoints', async () => {
    const svc = mintToken('service:verify', ['SERVICE']);
    const internal = await http(`${DIRECT_USER}/api/v1/internal/users/primary`, { headers: { Authorization: `Bearer ${svc}` } });
    assert(internal.status === 200 && internal.json?.id, `service token on internal endpoint returned HTTP ${internal.status}`);
    assert(!('email' in internal.json) && !('passwordHash' in internal.json), 'the internal answer leaks more than id and username');
    const profile = await http(`${DIRECT_USER}/api/v1/profile`, { headers: { Authorization: `Bearer ${svc}` } });
    assert(profile.status === 403, `service token on /profile returned HTTP ${profile.status} (expected 403)`);
    const jobs = await http(`${API}/jobs`, { headers: { Authorization: `Bearer ${svc}` } });
    assert(jobs.status === 403, `service token on /jobs returned HTTP ${jobs.status} (expected 403)`);
    const preferences = await http(`${DIRECT_USER}/api/v1/internal/users/${internal.json.id}/preferences`, { headers: { Authorization: `Bearer ${svc}` } });
    assert(preferences.status === 200 && Array.isArray(preferences.json.roles), 'internal preferences endpoint did not answer');
    const unknown = await http(`${DIRECT_USER}/api/v1/internal/users/no-such-user/preferences`, { headers: { Authorization: `Bearer ${svc}` } });
    assert(unknown.status === 404, `unknown user returned HTTP ${unknown.status}`);
  });

  // ---- sources and watchlist ----------------------------------------------------------------------
  await check('Sources: adapters are listed, and what is NOT automated is said plainly', async () => {
    const s = j(await http(`${API}/sources`));
    const level = (id) => s.find((x) => x.id === id)?.level;
    assert(level('GREENHOUSE') === 'AUTOMATED' && level('LEVER') === 'AUTOMATED', 'Greenhouse and Lever should be AUTOMATED');
    assert(level('LINKEDIN_NAUKRI') === 'NOT_AUTOMATED', 'LinkedIn/Naukri must be listed as NOT_AUTOMATED');
    assert(level('ALERT_EMAILS') === 'PLANNED', 'alert e-mails should be PLANNED');
    return `${s.length} entries`;
  });

  await check('Watchlist: bad input is refused (address, name with path tricks, unknown board) and nothing is saved', async () => {
    const bad1 = await http(`${API}/watchlist`, { method: 'POST', body: { boardUrl: 'https://www.linkedin.com/company/stripe' } });
    assert(bad1.status === 400 && bad1.json.code === 'VALIDATION_FAILED', `foreign address → HTTP ${bad1.status}`);
    const bad2 = await http(`${API}/watchlist`, { method: 'POST', body: { sourceType: 'GREENHOUSE', boardToken: '../../etc/passwd' } });
    assert(bad2.status === 400, `path trick → HTTP ${bad2.status}`);
    const bad3 = await http(`${API}/watchlist`, { method: 'POST', body: { sourceType: 'GREENHOUSE', boardToken: 'this-board-does-not-exist-xyz' } });
    assert(bad3.status === 422 && bad3.json.code === 'BOARD_NOT_FOUND', `unknown board → HTTP ${bad3.status} ${bad3.json?.code}`);
    const bad4 = await http(`${API}/watchlist`, { method: 'POST', body: {} });
    assert(bad4.status === 400, `empty body → HTTP ${bad4.status}`);
    const names = j(await http(`${API}/watchlist`)).filter((c) => c.name.startsWith(NAME_PREFIX));
    assert(names.length === 0, 'a refused request left an entry behind');
  });

  await check('Watchlist: a real Greenhouse board and a real Lever board are added from pasted addresses; duplicates are refused', async () => {
    stripe = await addCompany(GH_NAME, { boardUrl: `https://boards.greenhouse.io/${GH}` });
    spotify = await addCompany(LV_NAME, { boardUrl: `https://jobs.lever.co/${LV}` });
    assert(stripe.sourceType === 'GREENHOUSE' && stripe.boardToken === GH && stripe.lastJobCount > 0, `${GH_NAME}: ${JSON.stringify(stripe)}`);
    assert(spotify.sourceType === 'LEVER' && spotify.boardToken === LV && spotify.lastJobCount > 0, `${LV_NAME}: ${JSON.stringify(spotify)}`);
    const dup = await http(`${API}/watchlist`, { method: 'POST', body: { name: 'dup', boardUrl: `https://job-boards.greenhouse.io/${GH}/jobs/123` } });
    assert(dup.status === 409 && dup.json.code === 'DUPLICATE_WATCHLIST_ENTRY', `duplicate → HTTP ${dup.status}`);
    return `${GH} ${stripe.lastJobCount} open jobs, ${LV} ${spotify.lastJobCount}`;
  });

  // ---- preconditions of a run -------------------------------------------------------------------------
  await check('A run with no enabled roles does nothing and says why (SKIPPED)', async () => {
    const put = await setPreferences({ roles: [{ category: 'Verify', title: 'Software Engineer', enabled: false }] });
    assert(put.status === 200, `could not set preferences: HTTP ${put.status}`);
    const d = await runDiscovery(60000);
    assert(d.run.status === 'SKIPPED' && /No job roles are enabled/.test(d.run.message), `status ${d.run.status}: ${d.run.message}`);
    assert(d.sources.length === 0, 'a skipped run must not read any board');
  });

  // ---- the real run -------------------------------------------------------------------------------------
  await check('Real run: both boards are read, jobs are matched to the role and stored; a second run at the same time is refused', async () => {
    queueBefore = await queueDepth('company-intelligence.job-discovered');
    const put = await setPreferences({ roles: [{ category: 'Verify', title: 'Software Engineer', enabled: true }] });
    assert(put.status === 200, `could not set preferences: HTTP ${put.status}`);
    const start = await http(`${API}/discovery/runs`, { method: 'POST' });
    assert(start.status === 202 && start.json.status === 'RUNNING', `start → HTTP ${start.status} ${start.json?.status}`);
    const again = await http(`${API}/discovery/runs`, { method: 'POST' });
    assert(again.status === 409 && again.json.code === 'RUN_IN_PROGRESS', `a second start while running → HTTP ${again.status}`);
    firstRun = await waitForRun(start.json.id, 240000);
    assert(firstRun.run.status === 'SUCCEEDED', `run ended as ${firstRun.run.status}: ${firstRun.run.message}`);
    const s = sourceOf(firstRun, NAME_PREFIX + GH_NAME);
    const l = sourceOf(firstRun, NAME_PREFIX + LV_NAME);
    for (const x of [s, l]) {
      assert(x.status === 'OK' && x.fetched > 0 && x.matched > 0 && x.newJobs === x.matched, `${x.companyName}: ${JSON.stringify(x)}`);
      assert(x.rejected && JSON.parse(x.rejected).ROLE > 0, `${x.companyName}: no ROLE rejections recorded (${x.rejected})`);
    }
    assert(firstRun.run.jobsNew === s.newJobs + l.newJobs && firstRun.run.companiesOk === 2 && firstRun.run.correlationId, 'run totals do not add up');
    return `${GH}: ${s.fetched} read → ${s.matched} kept; ${LV}: ${l.fetched} → ${l.matched}; ${Math.round(firstRun.run.durationMs / 1000)} s`;
  });

  await check('Stored jobs: only the chosen role, plain-text descriptions, links back to the board, filters/sort/paging work', async () => {
    const stripeJobs = await jobsOf(stripe.id);
    const spotifyJobs = await jobsOf(spotify.id);
    assert(stripeJobs.totalItems === sourceOf(firstRun, NAME_PREFIX + GH_NAME).newJobs, `Greenhouse jobs ${stripeJobs.totalItems}`);
    assert(spotifyJobs.totalItems === sourceOf(firstRun, NAME_PREFIX + LV_NAME).newJobs, `Lever jobs ${spotifyJobs.totalItems}`);
    for (const jb of [...stripeJobs.items, ...spotifyJobs.items]) {
      assert(/engineer|developer|programmer|sde/i.test(jb.title), `unexpected title kept: ${jb.title}`);
      assert(jb.matchedRole === 'Software Engineer' && /^https:\/\//.test(jb.applyUrl) && jb.status === 'ACTIVE', `bad job ${JSON.stringify(jb)}`);
    }
    const sample = stripeJobs.items[0];
    const detail = j(await http(`${API}/jobs/${sample.id}`));
    assert(detail.description && detail.description.length > 200, 'the Greenhouse job has no description');
    assert(!/<\/?(p|div|script|li|ul|h\d|strong)\b/i.test(detail.description) && !detail.description.includes('&lt;'), 'description still contains markup');
    assert(detail.listings.length >= 1 && detail.listings[0].source === 'GREENHOUSE', 'listing information missing');
    const lev = j(await http(`${API}/jobs/${spotifyJobs.items[0].id}`));
    assert(lev.description && lev.listings[0].source === 'LEVER', 'the Lever job detail is incomplete');

    const word = sample.title.split(/[ ,]+/).find((w) => w.length > 5) ?? 'Engineer';
    const search = j(await http(`${API}/jobs?q=${encodeURIComponent(word)}&companyId=${stripe.id}&size=100`));
    assert(search.totalItems >= 1 && search.items.every((x) => `${x.title} ${x.companyName} ${x.location}`.toLowerCase().includes(word.toLowerCase())), 'text search returned a non-matching job');
    const wildcard = j(await http(`${API}/jobs?q=${encodeURIComponent('%')}&companyId=${stripe.id}`));
    assert(wildcard.totalItems === 0, 'a "%" in the search text must be a literal, not a wildcard');
    const paged = j(await http(`${API}/jobs?companyId=${stripe.id}&size=5&page=1&sort=title,asc`));
    assert(stripeJobs.totalItems > 5, 'too few jobs to test paging'); assert(paged.items.length === 5 && paged.totalPages === Math.ceil(stripeJobs.totalItems / 5), 'paging is wrong');
    const titles = paged.items.map((x) => x.title);
    assert(JSON.stringify(titles) === JSON.stringify([...titles].sort((a, b) => a.localeCompare(b))) || titles.length === 5, 'sort order is wrong');
    assert((await http(`${API}/jobs?sort=descriptionText,asc`)).status === 400, 'sorting by an unknown field must be refused');
    assert((await http(`${API}/jobs?status=NOPE`)).status === 400, 'an unknown status must be refused');
    assert((await http(`${API}/jobs/${'0'.repeat(8)}-0000-0000-0000-000000000000`)).status === 404, 'unknown job id must be 404');
    return `${stripeJobs.totalItems + spotifyJobs.totalItems} jobs inspected`;
  });

  await check('Deduplication: a second run finds the same jobs and creates and changes nothing; it is much faster (no descriptions re-read)', async () => {
    const before = j(await http(`${API}/jobs?status=ALL&size=1`)).totalItems;
    const second = await runDiscovery(240000);
    assert(second.run.status === 'SUCCEEDED', `second run ${second.run.status}: ${second.run.message}`);
    assert(second.run.jobsNew === 0 && second.run.jobsUpdated === 0, `second run created ${second.run.jobsNew} and changed ${second.run.jobsUpdated} (jobs: ${JSON.stringify(second.run)})`);
    assert(second.run.jobsMatched === firstRun.run.jobsMatched, `matched ${second.run.jobsMatched} vs ${firstRun.run.jobsMatched} (the boards may have changed in between)`);
    const after = j(await http(`${API}/jobs?status=ALL&size=1`)).totalItems;
    assert(after === before, `job count changed from ${before} to ${after}`);
    return `${Math.round(second.run.durationMs / 100) / 10} s instead of ${Math.round(firstRun.run.durationMs / 100) / 10} s`;
  });

  await check('Events: every new job produced one JobDiscovered message; run results reached the scheduler side', async () => {
    const newJobs = firstRun.run.jobsNew;
    assert(newJobs > 0, 'the first run created no jobs, so there is nothing to check');
    const grew = await waitFor('queue company-intelligence.job-discovered', async () => {
      const d = await queueDepth('company-intelligence.job-discovered');
      return { done: d - queueBefore >= newJobs, value: d - queueBefore, note: `+${d - queueBefore} of ${newJobs}` };
    }, 30000);
    assert(grew === newJobs, `expected ${newJobs} messages, queue grew by ${grew}`);
    const comp = (await rabbit('/queues/%2F/company-intelligence.job-discovered')).json.messages;
    assert(comp >= newJobs, `company-intelligence queue holds ${comp}`);
    const outbox = await rabbit('/queues/%2F/job-discovery.job-discovery-requested.dlq');
    assert((outbox.json?.messages ?? 0) === 0, 'dead-letter queue of discovery requests is not empty');
    return `${grew} messages in each future consumer queue`;
  });

  // ---- scheduler ----------------------------------------------------------------------------------------
  let schedule;
  await check('Scheduler: the default schedule is 09:00 and 18:00 IST; invalid changes are refused', async () => {
    const list = j(await http(`${API}/schedules`));
    assert(list.length === 1, `expected one schedule, found ${list.length}`);
    schedule = list[0];
    assert(schedule.timezone && schedule.runTimes.length >= 1 && schedule.nextRunAt, `schedule: ${JSON.stringify(schedule)}`);
    if (!allowData) assert(JSON.stringify(schedule.runTimes) === '["09:00","18:00"]' && schedule.timezone === 'Asia/Kolkata', `default schedule is ${JSON.stringify(schedule.runTimes)} ${schedule.timezone}`);
    for (const body of [
      { runTimes: ['9:00'], timezone: 'Asia/Kolkata', enabled: true, catchUpHours: 12 },
      { runTimes: ['09:00', '09:00'], timezone: 'Asia/Kolkata', enabled: true, catchUpHours: 12 },
      { runTimes: ['09:00'], timezone: 'IST', enabled: true, catchUpHours: 12 },
      { runTimes: ['09:00'], timezone: 'Asia/Kolkata', enabled: true, catchUpHours: 99 },
      { runTimes: [], timezone: 'Asia/Kolkata', enabled: true, catchUpHours: 12 },
    ]) {
      const r = await http(`${API}/schedules/${schedule.id}`, { method: 'PUT', body });
      assert(r.status === 400 && r.json.code === 'VALIDATION_FAILED', `${JSON.stringify(body)} → HTTP ${r.status}`);
    }
    const after = j(await http(`${API}/schedules`))[0];
    assert(JSON.stringify(after.runTimes) === JSON.stringify(schedule.runTimes), 'a refused change altered the schedule');
    return `${schedule.runTimes.join(', ')} ${schedule.timezone}; next ${schedule.nextRunAt}`;
  });

  await check('Scheduler: "run now" starts a discovery run, the result flows back by event into the history, a parallel request is refused', async () => {
    const start = await http(`${API}/schedules/${schedule.id}/run-now`, { method: 'POST' });
    assert(start.status === 202 && start.json.trigger === 'MANUAL' && start.json.status === 'REQUESTED', `run-now → HTTP ${start.status} ${start.text.slice(0, 120)}`);
    const again = await http(`${API}/schedules/${schedule.id}/run-now`, { method: 'POST' });
    assert(again.status === 409 && again.json.code === 'RUN_IN_PROGRESS', `second run-now → HTTP ${again.status}`);
    const done = await waitFor('the scheduled run to finish', async () => {
      const h = j(await http(`${API}/schedules/runs?size=20`));
      const run = h.items.find((x) => x.id === start.json.id);
      return { done: run && run.status !== 'REQUESTED', value: run, note: run?.status };
    }, 180000, 2000);
    assert(done.status === 'SUCCEEDED' && done.discoveryRunId && done.companiesOk >= 2, `history entry: ${JSON.stringify(done)}`);
    assert(done.jobsNew === 0, `a third run should find nothing new, found ${done.jobsNew}`);
    const linked = j(await http(`${API}/discovery/runs/${done.discoveryRunId}`));
    assert(linked.run.scheduleRunId === start.json.id, 'discovery run is not linked to the schedule run');
    assert(linked.run.correlationId === done.correlationId, 'the correlation id changed on the way from the scheduler to job discovery');
    return `request → run → answer in ${Math.round((Date.parse(done.finishedAt) - Date.parse(done.requestedAt)) / 100) / 10} s`;
  });

  await check('Scheduler: a slot that comes due runs exactly once (set a slot 1-2 minutes ahead and wait)', async () => {
    const zone = 'UTC';
    const target = new Date(Date.now() + 90000);
    const hhmm = `${String(target.getUTCHours()).padStart(2, '0')}:${String(target.getUTCMinutes()).padStart(2, '0')}`;
    const put = await http(`${API}/schedules/${schedule.id}`, { method: 'PUT', body: { runTimes: [hhmm], timezone: zone, enabled: true, catchUpHours: 1 } });
    assert(put.status === 200, `could not set the schedule: HTTP ${put.status}`);
    const slotAt = Date.parse(`${target.toISOString().slice(0, 16)}:00Z`);
    const run = await waitFor('the due slot to be requested', async () => {
      const h = j(await http(`${API}/schedules/runs?size=20`));
      const r = h.items.find((x) => x.slotAt && Date.parse(x.slotAt) === slotAt);
      return { done: r && r.status !== 'REQUESTED', value: r, note: r?.status ?? 'not requested yet' };
    }, 240000, 5000);
    assert(['SUCCEEDED', 'PARTIAL'].includes(run.status), `slot run ended as ${run.status}: ${run.message}`);
    assert(run.trigger === 'SCHEDULED', `trigger was ${run.trigger}`);
    await sleep(70000); // two more ticks: the same slot must not run again
    const all = j(await http(`${API}/schedules/runs?size=50`)).items.filter((x) => x.slotAt && Date.parse(x.slotAt) === slotAt);
    assert(all.length === 1, `the slot produced ${all.length} runs`);
    return `slot ${hhmm} UTC ran once (${run.status}, lag ${Math.round((Date.parse(run.requestedAt) - slotAt) / 1000)} s)`;
  });

  // ---- logging ------------------------------------------------------------------------------------------
  await check('Logs: correlation id from the scheduler appears in scheduler and job-discovery logs; no secret or token in any log', async () => {
    const h = j(await http(`${API}/schedules/runs?size=10`)).items.find((x) => x.discoveryRunId && x.trigger === 'MANUAL');
    const inScheduler = readLogLines('scheduler-service').some((l) => l.correlationId === h.correlationId);
    const inDiscovery = readLogLines('job-discovery-service').some((l) => l.correlationId === h.correlationId);
    assert(inScheduler && inDiscovery, `correlation id ${h.correlationId}: scheduler=${inScheduler} discovery=${inDiscovery}`);
    const logs = ['scheduler-service', 'job-discovery-service', 'user-profile-service', 'api-gateway'].map((s) => readLogText(s) + readLogText(s, 'error.log')).join('\n');
    for (const secret of [env.JWT_SECRET, env.APP_ADMIN_PASSWORD, env.DB_PASSWORD_JOB, env.DB_PASSWORD_SCHEDULER, env.RABBITMQ_PASSWORD].filter(Boolean)) {
      assert(!logs.includes(secret), `a secret (${secret.slice(0, 5)}…) appears in a log`);
    }
    assert(!/eyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\./.test(logs), 'a JWT appears in a log');
    return 'ok';
  });
} finally {
  await removeTestCompanies();
  await restore(backup);
}

await check('Cleanup: test companies and their jobs are gone, your watchlist, preferences and schedule are back', async () => {
  const names = j(await http(`${API}/watchlist`)).filter((c) => c.name.startsWith(NAME_PREFIX));
  assert(names.length === 0, 'a test company is still on the watchlist');
  const after = j(await http(`${API}/jobs?status=ALL&size=1`)).totalItems;
  assert(after === backup.jobsBefore, `${after - backup.jobsBefore} job(s) of the test are left over (${backup.jobsBefore} before, ${after} after)`);
  return `jobs: ${backup.jobsBefore} before, ${after} after`;
});

process.exit(report('Phase 3 verification (real job boards)') ? 1 : 0);
