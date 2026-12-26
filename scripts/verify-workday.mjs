#!/usr/bin/env node
/**
 * End-to-end check of the Workday source against the REAL career sites of Nvidia, Broadcom and Morgan Stanley and the
 * running system: adding from pasted addresses, refusal of bad input, a discovery run, what was stored, a second run.
 *
 *   node scripts/verify-workday.mjs          # only on a fresh installation (no watchlist, no jobs)
 *   node scripts/verify-workday.mjs --yes    # also when you already use the app: your watchlist entries are disabled
 *                                            #   for the test, your preferences are replaced and restored afterwards
 *
 * Needs internet access. It reads politely (about 30-60 requests per company). Companies and jobs it creates are deleted.
 */
import { assert, check, http, login, report } from './lib/verify-common.mjs';
import { API, addCompany, j, jobsOf, protectUserData, quietWatchlist, removeTestCompanies, restore, runDiscovery, setPreferences, sourceOf, NAME_PREFIX } from './lib/phase3-helpers.mjs';

const allowData = process.argv.includes('--yes');
await login();
const backup = await protectUserData({ allowData });
await quietWatchlist(backup);

const SITES = [
  { name: 'Nvidia', url: 'https://nvidia.wd5.myworkdayjobs.com/NVIDIAExternalCareerSite', token: 'nvidia:wd5:NVIDIAExternalCareerSite' },
  { name: 'Broadcom', url: 'https://broadcom.wd1.myworkdayjobs.com/External_Career', token: 'broadcom:wd1:External_Career' },
  { name: 'Morgan Stanley', url: 'https://ms.wd5.myworkdayjobs.com/en-US/External', token: 'ms:wd5:External' },
];
const INDIA = /india|bengaluru|bangalore|hyderabad|pune|mumbai|gurgaon|gurugram|noida|chennai|delhi|\bIND-/i;
const companies = {};
let firstRun;

try {
  await check('Sources: Workday is listed as AUTOMATED', async () => {
    const s = j(await http(`${API}/sources`));
    assert(s.find((x) => x.id === 'WORKDAY')?.level === 'AUTOMATED', 'Workday should be AUTOMATED');
  });

  await check('Watchlist: bad Workday input is refused and nothing is saved', async () => {
    const foreign = await http(`${API}/watchlist`, { method: 'POST', body: { boardUrl: 'https://nvidia.wd5.myworkdayjobs.com.evil.example/Site' } });
    assert(foreign.status === 400, `look-alike host → HTTP ${foreign.status}`);
    const trick = await http(`${API}/watchlist`, { method: 'POST', body: { sourceType: 'WORKDAY', boardToken: 'nvidia:wd5:../x' } });
    assert(trick.status === 400, `path trick → HTTP ${trick.status}`);
    const wrongForm = await http(`${API}/watchlist`, { method: 'POST', body: { sourceType: 'WORKDAY', boardToken: 'nvidia' } });
    assert(wrongForm.status === 400, `name without tenant:pod:site → HTTP ${wrongForm.status}`);
    const unknown = await http(`${API}/watchlist`, { method: 'POST', body: { boardUrl: 'https://nvidia.wd5.myworkdayjobs.com/NoSuchSiteXyz' } });
    assert(unknown.status === 422 && unknown.json.code === 'BOARD_NOT_FOUND', `unknown site → HTTP ${unknown.status} ${unknown.json?.code}`);
    const left = j(await http(`${API}/watchlist`)).filter((c) => c.name.startsWith(NAME_PREFIX));
    assert(left.length === 0, 'a refused request left an entry behind');
  });

  await check('Watchlist: Nvidia, Broadcom and Morgan Stanley are added from the pasted career-page addresses', async () => {
    const parts = [];
    for (const s of SITES) {
      const c = await addCompany(s.name, { boardUrl: s.url });
      assert(c.sourceType === 'WORKDAY' && c.boardToken === s.token && c.lastJobCount > 0, `${s.name}: ${JSON.stringify(c)}`);
      companies[s.name] = c;
      parts.push(`${s.name} ${c.lastJobCount} jobs`);
    }
    const dup = await http(`${API}/watchlist`, { method: 'POST', body: { name: 'dup', boardUrl: SITES[0].url + '/job/India-Pune/x_JR1' } });
    assert(dup.status === 409, `duplicate → HTTP ${dup.status}`);
    return parts.join(', ');
  });

  await check('Real run: India jobs are read from all three sites and matched to the role and the places', async () => {
    const put = await setPreferences({
      roles: [{ category: 'Verify', title: 'Software Engineer', enabled: true }, { category: 'Verify', title: 'Java Developer', enabled: true }],
      locations: ['India', 'Bengaluru', 'Bangalore', 'Pune', 'Hyderabad', 'Mumbai', 'Gurugram', 'Chennai'],
    });
    assert(put.status === 200, `could not set preferences: HTTP ${put.status}`);
    firstRun = await runDiscovery(420000);
    assert(firstRun.run.status === 'SUCCEEDED', `run ended as ${firstRun.run.status}: ${firstRun.run.message}`);
    const parts = [];
    for (const s of SITES) {
      const x = sourceOf(firstRun, NAME_PREFIX + s.name);
      assert(x.status === 'OK' && x.fetched > 0, `${s.name}: ${JSON.stringify(x)}`);
      parts.push(`${s.name}: ${x.fetched} read → ${x.matched} kept (${x.newJobs} new)`);
    }
    return `${parts.join('; ')}; ${Math.round(firstRun.run.durationMs / 1000)} s`;
  });

  await check('Stored jobs: Indian places only (also for "N Locations" postings), plain-text descriptions, working addresses', async () => {
    let inspected = 0;
    let multi = 0;
    for (const s of SITES) {
      const jobs = await jobsOf(companies[s.name].id);
      const x = sourceOf(firstRun, NAME_PREFIX + s.name);
      assert(jobs.totalItems === x.newJobs, `${s.name}: ${jobs.totalItems} stored but ${x.newJobs} new`);
      assert(x.newJobs > 0, `${s.name}: no job matched (the test needs at least one)`);
      for (const jb of jobs.items) {
        assert(/engineer|developer|programmer|sde|software/i.test(jb.title), `${s.name}: unexpected title kept: ${jb.title}`);
        assert(INDIA.test(jb.location ?? ''), `${s.name}: "${jb.title}" is not in India: ${jb.location}`);
        assert(jb.applyUrl.startsWith(`https://${s.token.split(':')[0]}.${s.token.split(':')[1]}.myworkdayjobs.com/`) && jb.status === 'ACTIVE', `${s.name}: bad address ${jb.applyUrl}`);
        inspected++;
        if ((jb.location ?? '').includes(';')) multi++;
      }
      const detail = j(await http(`${API}/jobs/${jobs.items[0].id}`));
      assert(detail.description && detail.description.length > 200, `${s.name}: the job has no description`);
      assert(!/<\/?(p|div|script|li|ul|h\d|strong|span|br)\b/i.test(detail.description) && !detail.description.includes('&lt;'), `${s.name}: description still contains markup`);
      assert(detail.listings[0].source === 'WORKDAY' && detail.listings[0].boardToken === s.token, `${s.name}: listing information wrong`);
    }
    return `${inspected} jobs inspected; ${multi} with several places resolved from the details`;
  });

  await check('Deduplication: a second run finds the same jobs and creates nothing new', async () => {
    const second = await runDiscovery(420000);
    assert(second.run.status === 'SUCCEEDED', `second run ended as ${second.run.status}: ${second.run.message}`);
    for (const s of SITES) {
      const a = sourceOf(firstRun, NAME_PREFIX + s.name);
      const b = sourceOf(second, NAME_PREFIX + s.name);
      assert(b.status === 'OK' && b.newJobs === 0 && b.closedJobs === 0, `${s.name}: second run ${JSON.stringify(b)}`);
      assert(b.matched >= a.matched - 1 && b.matched <= a.matched, `${s.name}: matched ${a.matched} then ${b.matched}`);
    }
    return `${Math.round(firstRun.run.durationMs / 1000)} s then ${Math.round(second.run.durationMs / 1000)} s`;
  });
} finally {
  try {
    await removeTestCompanies();
    await restore(backup);
  } catch (e) {
    console.error('Cleanup problem:', e.message);
  }
}
process.exit(report('Workday source verification') === 0 ? 0 : 1);
