#!/usr/bin/env node
/**
 * OPTIONAL browser check of the Phase 3 screens (Job Discovery, Job Details, Company Watchlist, Scheduler
 * Configuration, Integration Settings, System Logs) in headless Chromium against the RUNNING system, reading one
 * real Greenhouse board over the internet.
 *
 *   Needs: backend running (scripts/start-services.*), `ng serve` on http://127.0.0.1:4200 (or set UI_URL),
 *          Playwright for Node:  npm i -g playwright && npx playwright install chromium
 *   Run:   node scripts/verify-ui-phase3.cjs
 *
 * It needs a FRESH installation: it refuses to start when the watchlist has entries or jobs exist. It temporarily sets
 * your Job Preferences and the schedule to test values and puts them back; the company and jobs it creates are
 * deleted at the end. Screenshots go to logs/ui-check/.
 */
const { chromium } = require('playwright');
const fs = require('node:fs');
const path = require('node:path');
const ROOT = path.resolve(__dirname, '..');

const env = Object.fromEntries(fs.readFileSync(path.join(ROOT, '.env'), 'utf8').split('\n').filter((l) => l && !l.startsWith('#') && l.includes('=')).map((l) => [l.slice(0, l.indexOf('=')), l.slice(l.indexOf('=') + 1)]));
const USER = env.APP_ADMIN_USERNAME || 'admin';
const PASS = env.APP_ADMIN_PASSWORD;
const BASE = process.env.UI_URL ?? 'http://127.0.0.1:4200';
const GATEWAY = process.env.GATEWAY_URL ?? 'http://127.0.0.1:8080';
const SHOTS = path.join(ROOT, 'logs', 'ui-check');
fs.mkdirSync(SHOTS, { recursive: true });
const BOARD = process.env.UI_TEST_BOARD ?? 'figma'; // a public Greenhouse board used for the test

const results = [];
async function step(name, fn) {
  try { const note = await fn(); results.push({ name, ok: true }); console.log('PASS', name, note ?? ''); }
  catch (e) { results.push({ name, ok: false }); console.log('FAIL', name, '-', e.message.split('\n').slice(0, 4).join(' | ')); }
}
const ok = (c, m) => { if (!c) throw new Error(m); };
const eventually = async (fn, msg, timeout = 8000) => {
  const end = Date.now() + timeout;
  while (Date.now() < end) { try { if (await fn()) return; } catch { /* retry */ } await new Promise((r) => setTimeout(r, 150)); }
  throw new Error(msg);
};

let token;
const api = async (method, p, body) => {
  const r = await fetch(`${GATEWAY}/api/v1${p}`, { method, headers: { 'content-type': 'application/json', authorization: `Bearer ${token}` }, body: body ? JSON.stringify(body) : undefined });
  const text = await r.text();
  return { status: r.status, json: text ? JSON.parse(text) : undefined };
};

(async () => {
  const login = await fetch(`${GATEWAY}/api/v1/auth/login`, { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ username: USER, password: PASS }) }).then((r) => r.json());
  token = login.accessToken;
  const watch = (await api('GET', '/watchlist')).json;
  const jobs = (await api('GET', '/jobs?status=ALL&size=1')).json;
  if (watch.length > 0 || jobs.totalItems > 0) {
    console.error('\nYour installation already has companies or jobs, so this check will not run (it expects a fresh installation).\n');
    process.exit(3);
  }
  const prefsBackup = (await api('GET', '/preferences')).json;
  const scheduleBackup = (await api('GET', '/schedules')).json[0];
  const put = await api('PUT', '/preferences', { ...prefsBackup, postedWithinDays: null, locations: [], workModes: [], requiredSkills: [], excludedKeywords: [], excludedTitles: [], excludedCompanies: [], roles: [{ category: 'UI check', title: 'Software Engineer', enabled: true }] });
  if (put.status !== 200) { console.error('could not set test preferences', put.status); process.exit(2); }

  const browser = await chromium.launch();
  const page = await (await browser.newContext({ viewport: { width: 1360, height: 900 } })).newPage();
  page.setDefaultTimeout(15000);
  const consoleErrors = [];
  page.on('console', (m) => { if (m.type() === 'error') consoleErrors.push(m.text()); });
  page.on('pageerror', (e) => consoleErrors.push('pageerror: ' + e.message));
  const shot = (n) => page.screenshot({ path: path.join(SHOTS, n + '.png') });
  // Top navigation: the Dashboard and the current section's tabs are plain links; every screen is also in its section's menu.
  const nav = async (name) => {
    const bar = page.locator('nav.app-nav');
    const direct = bar.getByRole('link', { name, exact: true });
    if (await direct.count()) return direct.first().click();
    for (const trigger of await bar.locator('button.group-trigger').all()) {
      await trigger.click();
      const item = page.locator('.nav-menu').getByRole('menuitem', { name, exact: true });
      if (await item.count()) return item.click();
      await page.keyboard.press('Escape');
    }
    throw new Error('No navigation entry called ' + name);
  };

  try {
    await step('Sign in', async () => {
      await page.goto(BASE + '/login');
      await page.getByLabel('Username').fill(USER);
      await page.getByLabel('Password').fill(PASS);
      await page.getByRole('button', { name: 'Sign in' }).click();
      await page.waitForURL(/\/dashboard$/);
    });

    await step('Job Discovery with an empty watchlist says what to do', async () => {
      await nav('Job Discovery');
      await page.getByRole('heading', { name: 'Job Discovery' }).waitFor();
      await page.getByText('Your watchlist is empty.').waitFor();
      await shot('p3-01-empty-discovery');
    });

    await step('Watchlist: empty input and a foreign address are explained inside the dialog', async () => {
      await nav('Company Watchlist');
      await page.getByRole('heading', { name: 'Company Watchlist' }).waitFor();
      await page.getByText('No companies yet.').waitFor();
      await page.getByRole('button', { name: 'Add a company' }).click();
      const dlg = page.getByRole('dialog');
      await dlg.getByRole('button', { name: 'Save' }).click();
      await dlg.getByText('Paste the job-board address, or choose the source').waitFor();
      await dlg.getByLabel('Job-board address').fill('https://www.linkedin.com/company/figma');
      await dlg.getByRole('button', { name: 'Save' }).click();
      await dlg.getByText(/not a Greenhouse or Lever job board|use an address like/).first().waitFor();
    });

    await step('Watchlist: a board that does not exist is refused with its name in the message', async () => {
      const dlg = page.getByRole('dialog');
      await dlg.getByLabel('Job-board address').fill('https://boards.greenhouse.io/this-board-does-not-exist-xyz');
      await dlg.getByRole('button', { name: 'Save' }).click();
      await dlg.getByText(/There is no Greenhouse job board called "this-board-does-not-exist-xyz"/).waitFor();
      await shot('p3-02-board-not-found');
    });

    await step('Watchlist: a real board is added from a pasted address and shows its open jobs', async () => {
      const dlg = page.getByRole('dialog');
      await dlg.getByLabel('Job-board address').fill(`https://boards.greenhouse.io/${BOARD}`);
      await dlg.getByLabel('Name to show').fill('UI check company');
      await dlg.getByRole('button', { name: 'Save' }).click();
      await dlg.waitFor({ state: 'detached', timeout: 20000 });
      const row = page.getByRole('row', { name: /UI check company/ });
      await row.waitFor();
      const text = await row.innerText();
      ok(/Greenhouse/.test(text) && new RegExp(BOARD).test(text) && /OK/.test(text) && /\d+ open jobs on the board/.test(text), `row: ${text}`);
      await shot('p3-03-watchlist');
    });

    await step('Watchlist: edit the name, switch the company off and on again', async () => {
      await page.getByRole('row', { name: /UI check company/ }).getByRole('button', { name: 'Edit' }).click();
      const dlg = page.getByRole('dialog');
      await dlg.getByLabel('Name to show').fill('UI check company (renamed)');
      await dlg.getByRole('button', { name: 'Save' }).click();
      await dlg.waitFor({ state: 'detached' });
      const row = page.getByRole('row', { name: /renamed/ });
      await row.waitFor();
      const toggle = row.getByRole('switch');
      await toggle.click();
      await eventually(async () => (await toggle.getAttribute('aria-checked')) === 'false', 'switch did not turn off');
      await eventually(async () => (await api('GET', '/watchlist')).json[0].enabled === false, 'the server did not store "off"');
      await toggle.click();
      await eventually(async () => (await toggle.getAttribute('aria-checked')) === 'true', 'switch did not turn on');
      await eventually(async () => (await api('GET', '/watchlist')).json[0].enabled === true, 'the server did not store "on"');
    });

    await step('Job Discovery: "Run discovery now" shows progress, reports the result, and fills the list', async () => {
      await nav('Job Discovery');
      await page.getByRole('heading', { name: 'Job Discovery' }).waitFor();
      await page.getByRole('button', { name: 'Run discovery now' }).click();
      await page.getByRole('button', { name: 'Discovery is running…' }).waitFor();
      await page.getByText(/Discovery finished: \d+ new jobs?/).waitFor({ timeout: 120000 });
      await eventually(async () => (await page.locator('table[aria-label="Discovered jobs"] tbody tr').count()) > 0, 'no jobs in the table');
      ok(await page.getByText('New', { exact: true }).first().isVisible(), 'no "New" badge on a job found just now');
      await shot('p3-04-jobs');
    });

    let firstTitle;
    await step('Job Discovery: search, status filter, sort and paging', async () => {
      const rows = page.locator('table[aria-label="Discovered jobs"] tbody tr');
      const total = Number((await page.locator('p[aria-live="polite"]').innerText()).match(/(\d+) job/)[1]);
      ok(total > 0, 'no total shown');
      firstTitle = (await rows.first().locator('a.job-link').innerText()).trim();
      const word = firstTitle.split(/[ ,]+/).find((w) => w.length > 5) ?? 'Engineer';
      await page.getByLabel('Search title, company or place').fill(word);
      await eventually(async () => {
        const t = (await page.locator('p[aria-live="polite"]').innerText()).match(/(\d+) job/);
        return t && Number(t[1]) <= total && (await rows.count()) > 0 && (await rows.allInnerTexts()).every((x) => x.toLowerCase().includes(word.toLowerCase()));
      }, 'the search did not narrow the list to matching jobs');
      await page.getByLabel('Search title, company or place').fill('zzzz-no-such-job');
      await page.getByText(/No jobs match/).waitFor();
      await page.getByLabel('Search title, company or place').fill('');
      await eventually(async () => (await rows.count()) > 0, 'list did not come back');
      await page.getByRole('combobox', { name: 'Show' }).click();
      await page.getByRole('option', { name: 'No longer listed' }).click();
      await page.getByText(/No jobs match/).waitFor();
      await page.getByRole('combobox', { name: 'Show' }).click();
      await page.getByRole('option', { name: 'Open jobs' }).click();
      await eventually(async () => (await rows.count()) > 0, 'open jobs did not come back');
      await page.getByRole('combobox', { name: 'Sort' }).click();
      await page.getByRole('option', { name: 'Title A–Z' }).click();
      await eventually(async () => {
        const titles = (await rows.locator('a.job-link').allInnerTexts()).map((x) => x.trim());
        return titles.length > 1 && JSON.stringify(titles) === JSON.stringify([...titles].sort((a, b) => a.localeCompare(b)));
      }, 'titles are not sorted A–Z');
      // the result toast of the run sits over the bottom-right corner where the pager is: dismiss it like a person would
      for (const b of await page.locator('.toast button[aria-label="Dismiss"]').all()) await b.click();
      const pager = page.locator('mat-paginator');
      // Angular Material lays a transparent touch-target over the page-size select and opens the select from it,
      // so a person clicks that overlay, not the select itself
      await pager.locator('.mat-mdc-paginator-touch-target').click();
      await page.getByRole('option', { name: '10', exact: true }).click();
      if (total > 10) {
        await eventually(async () => (await rows.count()) === 10, 'page size 10 not applied');
        await pager.getByRole('button', { name: 'Next page' }).click();
        await eventually(async () => (await pager.innerText()).includes('11'), 'next page not shown');
      }
      return `${total} jobs`;
    });

    await step('Job Details: full description as plain text, a safe link to the company site, and a way back', async () => {
      await page.getByRole('combobox', { name: 'Sort' }).click();
      await page.getByRole('option', { name: 'Newest found first' }).click();
      await page.locator('table[aria-label="Discovered jobs"] a.job-link').first().click();
      await page.waitForURL(/\/job-details\/[0-9a-f-]{36}$/);
      await page.getByRole('heading', { level: 1 }).waitFor();
      await page.getByRole('heading', { name: 'Description' }).waitFor();
      const desc = await page.locator('.description').innerText();
      ok(desc.length > 200 && !/<\/?(p|div|script|li|ul|h\d)\b/i.test(desc), 'description is empty or contains markup');
      const link = page.getByRole('link', { name: "Open on the company's site" });
      const href = await link.getAttribute('href');
      ok(/^https?:\/\//.test(href) && (await link.getAttribute('rel')).includes('noopener') && (await link.getAttribute('target')) === '_blank', `unsafe or missing link: ${href}`);
      await page.getByText('Why it was kept').waitFor();
      await shot('p3-05-job-details');
      await page.getByRole('link', { name: '← Back to Job Discovery' }).click();
      await page.getByRole('heading', { name: 'Job Discovery' }).waitFor();
      await page.goto(BASE + '/job-details'); // not in the menus: a job is opened from a list
      await page.getByText('Pick a job on the').waitFor();
    });

    await step('Job Details: an unknown id says so instead of showing an error page', async () => {
      await page.goto(BASE + '/job-details/00000000-0000-0000-0000-000000000000');
      await page.getByText('This job could not be loaded.').waitFor();
    });

    await step('Scheduler: default 09:00 / 18:00 IST with the next run, edit times, invalid zone explained, persists after reload', async () => {
      await nav('Scheduler Configuration');
      await page.getByRole('heading', { name: 'Scheduler Configuration' }).waitFor();
      await page.getByText(/Next run:/).waitFor();
      const chips = page.locator('app-chip-list-field mat-chip-row');
      await eventually(async () => (await chips.count()) === 2, 'expected the two default times');
      ok((await page.getByLabel('Time zone').inputValue()) === 'Asia/Kolkata', 'default zone is not Asia/Kolkata');
      const input = page.locator('app-chip-list-field input');
      await input.fill('7:30'); await input.press('Enter');
      await eventually(async () => (await chips.count()) === 3, 'new time not added');
      ok((await chips.allInnerTexts()).some((t) => t.includes('07:30')), '7:30 was not padded to 07:30');
      await page.getByLabel('Time zone').fill('Mars/Olympus');
      await page.getByRole('button', { name: 'Save schedule' }).click();
      await page.getByText(/is not a time-zone name/).waitFor();
      await page.getByLabel('Time zone').fill('Asia/Kolkata');
      await page.getByRole('button', { name: 'Save schedule' }).click();
      await page.getByText('Schedule saved.').waitFor();
      await page.reload();
      await eventually(async () => (await page.locator('app-chip-list-field mat-chip-row').count()) === 3, 'times not persisted');
      await shot('p3-06-scheduler');
    });

    await step('Scheduler: "Run discovery now" appears in the history, waits for the answer, then shows the result', async () => {
      const history = page.locator('table[aria-label="Scheduler run history"] tbody tr');
      const firstBefore = (await history.count()) ? await history.first().innerText() : '';
      await page.getByRole('button', { name: 'Run discovery now' }).click();
      await page.getByText('Discovery requested.').waitFor();
      const row = history.first();
      // earlier runs may already be in the history: wait until the new row is on top before judging it
      await eventually(async () => (await history.count()) > 0 && (await row.innerText()) !== firstBefore, 'the new run did not appear at the top of the history');
      ok(/Manual/.test(await row.innerText()), `newest history row is not the manual run: ${await row.innerText()}`);
      await eventually(async () => /Succeeded/.test(await row.innerText()), 'the run did not reach "Succeeded" in the history', 120000);
      ok(/Manual/.test(await row.innerText()) && /\d+ new jobs?/.test(await row.innerText()), `history row: ${await row.innerText()}`);
    });

    await step('Integration Settings: says plainly what is automated, planned and not automated', async () => {
      await nav('Integration Settings');
      await page.getByRole('heading', { name: 'Integration Settings' }).waitFor();
      await page.getByText('Greenhouse job boards').waitFor();
      const li = page.locator('ul.sources li', { hasText: 'LinkedIn and Naukri' });
      ok(/Not automated/.test(await li.innerText()) && /terms forbid automated access/.test(await li.innerText()), 'LinkedIn/Naukri entry is not honest');
      ok(/Planned/.test(await page.locator('ul.sources li', { hasText: 'Job-alert emails' }).innerText()), 'alert e-mails should be "Planned"');
    });

    await step('System Logs: runs are listed; details show each company and why jobs were left out; scheduled runs have their own tab', async () => {
      await nav('System Logs');
      await page.getByRole('heading', { name: 'System Logs' }).waitFor();
      const first = page.locator('table[aria-label="Discovery runs"] tbody tr').first();
      await first.waitFor();
      await first.getByRole('button', { name: 'Details' }).click();
      const inner = page.locator('table[aria-label="Companies in this run"]');
      await inner.waitFor();
      const text = await inner.innerText();
      ok(/UI check company/.test(text) && /not one of your roles/.test(text), `details: ${text}`);
      await page.getByText(/Reference:/).first().waitFor();
      await shot('p3-07-system-logs');
      await page.getByRole('tab', { name: 'Scheduled runs' }).click();
      await page.locator('table[aria-label="Scheduler runs"] tbody tr').first().waitFor();
    });

    await step('Watchlist: removing the company can also delete its jobs', async () => {
      await nav('Company Watchlist');
      await page.getByRole('row', { name: /renamed/ }).getByRole('button', { name: 'Remove' }).click();
      const dlg = page.getByRole('dialog');
      await dlg.getByLabel('Also delete the jobs found from this company').check();
      await dlg.getByRole('button', { name: 'Remove' }).click();
      await page.getByText('No companies yet.').waitFor();
      ok((await api('GET', '/jobs?status=ALL&size=1')).json.totalItems === 0, 'the jobs were not deleted with the company');
    });

    await step('No unexpected browser console errors', async () => {
      const relevant = consoleErrors.filter((m) => !/401|400|409|422|\[http-error\]|Failed to load resource/.test(m));
      ok(relevant.length === 0, relevant.slice(0, 3).join(' | '));
      return `${consoleErrors.length} expected 4xx messages ignored`;
    });
  } finally {
    await browser.close();
    // put everything back
    for (const c of (await api('GET', '/watchlist')).json) await api('DELETE', `/watchlist/${c.id}?deleteJobs=true`);
    await api('PUT', '/preferences', prefsBackup);
    await api('PUT', `/schedules/${scheduleBackup.id}`, { runTimes: scheduleBackup.runTimes, timezone: scheduleBackup.timezone, enabled: scheduleBackup.enabled, catchUpHours: scheduleBackup.catchUpHours });
  }
  const failed = results.filter((r) => !r.ok);
  console.log(`\n${results.length - failed.length}/${results.length} browser checks passed`);
  process.exit(failed.length ? 1 : 0);
})();
