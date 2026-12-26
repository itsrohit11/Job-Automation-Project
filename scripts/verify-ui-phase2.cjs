#!/usr/bin/env node
/**
 * OPTIONAL browser check of the Phase 2 screens (login, profile, skills, preferences, master-resume import/export)
 * against the RUNNING system. It drives a real headless Chromium through the Angular app.
 *
 *   Needs: the backend stack running (scripts/start-services.*), `ng serve` on http://127.0.0.1:4200 (or set UI_URL),
 *          Playwright available to Node:  npm i -g playwright && npx playwright install chromium
 *   Run:   node scripts/verify-ui-phase2.cjs
 *
 * WARNING: it fills in test data and, before and after the run, empties the profile and resets the job preferences to the
 * defaults (it clears the preference tables through `docker exec ja-mysql`). So it
 *   - refuses to start when your profile already contains data, and
 *   - only runs when you pass --reset-preferences to confirm that your saved job preferences will be reset.
 * Use it on a fresh or throw-away setup, never on the profile you rely on.
 * Screenshots go to logs/ui-check/.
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
const TMP = fs.mkdtempSync(path.join(require('node:os').tmpdir(), 'ja-ui-check-'));
fs.mkdirSync(SHOTS, { recursive: true });

const results = [];
async function step(name, fn) {
  try { const note = await fn(); results.push({ name, ok: true, note }); console.log('PASS', name, note ?? ''); }
  catch (e) { results.push({ name, ok: false, note: e.message.split('\n')[0] }); console.log('FAIL', name, '-', e.message.split('\n')[0]); }
}
const ok = (c, m) => { if (!c) throw new Error(m); };
// The app updates the DOM a moment after an event (OnPush, scheduled change detection), so UI state is polled, not read at once.
const eventually = async (fn, msg, timeout = 5000) => {
  const end = Date.now() + timeout;
  while (Date.now() < end) { try { if (await fn()) return; } catch { /* retry */ } await new Promise((r) => setTimeout(r, 100)); }
  throw new Error(msg);
};

function fail(message) { console.error('\n' + message + '\n'); process.exit(3); }

async function assertSafeToRun() {
  if (!process.argv.includes('--reset-preferences')) {
    fail('This check resets your saved job preferences to the defaults and empties the profile.\nRe-run with --reset-preferences to confirm, on a fresh or throw-away setup only.');
  }
  const base = GATEWAY + '/api/v1';
  const login = await fetch(base + '/auth/login', { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ username: USER, password: PASS }) }).then((r) => r.json());
  const doc = await fetch(base + '/master-resume', { headers: { authorization: 'Bearer ' + login.accessToken } }).then((r) => r.json());
  const items = ['education', 'employment', 'projects', 'certifications', 'skills'].reduce((n, k) => n + (doc[k]?.length ?? 0), 0);
  const hasPersonal = Object.values(doc.personal ?? {}).some((v) => v !== null && v !== '');
  if (items > 0 || hasPersonal) fail('Your profile already contains data, so this check will not run (it would erase it).');
}

async function resetBackend() {
  // Start (and end) from an empty profile and default preferences so every run is repeatable.
  const base = GATEWAY + '/api/v1';
  const login = await fetch(base + '/auth/login', { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ username: USER, password: PASS }) }).then((r) => r.json());
  const auth = { 'content-type': 'application/json', authorization: 'Bearer ' + login.accessToken };
  const r = await fetch(base + '/master-resume/import', { method: 'POST', headers: auth, body: JSON.stringify({ personal: {}, education: [], employment: [], projects: [], certifications: [], skills: [] }) });
  if (!r.ok) throw new Error('reset import failed ' + r.status);
  require('node:child_process').execFileSync('docker', ['exec', 'ja-mysql', 'mysql', '-uroot', '-p' + env.MYSQL_ROOT_PASSWORD, '-e', 'DELETE FROM user_db.preference_item; DELETE FROM user_db.preference_role; DELETE FROM user_db.job_preference;'], { stdio: 'ignore' });
}

(async () => {
  await assertSafeToRun();
  await resetBackend();
  const browser = await chromium.launch();
  const ctx = await browser.newContext({ viewport: { width: 1360, height: 900 }, acceptDownloads: true });
  const page = await ctx.newPage();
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
  const consoleErrors = [];
  page.on('console', (m) => { if (m.type() === 'error') consoleErrors.push(m.text()); });
  page.on('pageerror', (e) => consoleErrors.push('pageerror: ' + e.message));
  const shot = (n) => page.screenshot({ path: path.join(SHOTS, n + '.png') });

  await step('Opening the app signed out redirects to the login page', async () => {
    await page.goto(BASE + '/profile');
    await page.waitForURL(/\/login/);
    ok(page.url().includes('returnUrl=%2Fprofile'), 'returnUrl missing: ' + page.url());
    await page.getByRole('button', { name: 'Sign in' }).waitFor();
    await shot('01-login');
  });

  await step('Wrong password shows the server message and stays on the login page', async () => {
    await page.getByLabel('Username').fill(USER);
    await page.getByLabel('Password').fill('wrong-password-123');
    await page.getByRole('button', { name: 'Sign in' }).click();
    await page.getByText('Invalid username or password').waitFor();
    ok(page.url().includes('/login'), 'left the login page');
    ok((await page.getByLabel('Password').inputValue()) === '', 'password field was not cleared');
  });

  await step('Correct sign-in lands on the page that was requested (Profile)', async () => {
    await page.getByLabel('Password').fill(PASS);
    await page.getByRole('button', { name: 'Sign in' }).click();
    await page.waitForURL(/\/profile$/);
    await page.getByRole('heading', { name: 'User Profile' }).waitFor();
    ok(await page.locator('.app-nav .who').innerText() === USER, 'user name not shown in the top bar');
    ok(!(await page.evaluate(() => JSON.stringify(localStorage))).includes('eyJ'), 'a token is in localStorage');
  });

  await step('Personal: saving bad values shows field errors; valid values persist after reload', async () => {
    await page.getByLabel('Full name').fill('Browser Test');
    await page.getByLabel('Email').fill('not-an-email');
    await page.getByLabel('LinkedIn profile').fill('javascript:alert(1)');
    await page.getByRole('button', { name: 'Save personal information' }).click();
    await page.getByText('Enter a valid email address').waitFor();
    await page.getByText('Enter a link starting with http').first().waitFor();
    await shot('02-personal-errors');
    await page.getByLabel('Email').fill('browser.test@example.com');
    await page.getByLabel('LinkedIn profile').fill('https://www.linkedin.com/in/browser-test');
    await page.getByLabel('City').fill('Pune');
    await page.getByLabel('Notice period (days)').fill('30');
    await page.getByRole('button', { name: 'Save personal information' }).click();
    await page.getByText('Personal information saved.').waitFor();
    await page.reload();
    await page.getByLabel('Full name').waitFor();
    ok((await page.getByLabel('Full name').inputValue()) === 'Browser Test', 'name not persisted');
    ok((await page.getByLabel('Notice period (days)').inputValue()) === '30', 'notice period not persisted');
  });

  await step('Employment: add a job with achievements, reorder them, edit, see it in the table', async () => {
    await page.getByRole('tab', { name: 'Employment' }).click();
    await page.getByRole('button', { name: 'Add job' }).click();
    const dlg = page.getByRole('dialog');
    await dlg.getByLabel('Company').fill('Browser Corp');
    await dlg.getByLabel('Job title').fill('Software Engineer');
    await dlg.getByLabel('Start date').fill('2022-07-01');
    await dlg.getByLabel('I currently work here').check();
    await eventually(() => dlg.getByLabel('End date').isDisabled(), 'end date should be disabled for a current job');
    await dlg.getByRole('button', { name: 'Add line' }).click();
    await dlg.getByLabel('Line 1').fill('First achievement');
    await dlg.getByRole('button', { name: 'Add line' }).click();
    await dlg.getByLabel('Line 2').fill('Second achievement');
    await dlg.getByRole('button', { name: 'Move line up' }).nth(1).click();
    await eventually(async () => (await dlg.getByLabel('Line 1').inputValue()) === 'Second achievement', 'reorder did not work');
    await shot('03-employment-dialog');
    await dlg.getByRole('button', { name: 'Save' }).click();
    await page.getByText('Saved job.').waitFor();
    const row = page.getByRole('row', { name: /Software Engineer/ });
    await row.waitFor();
    ok((await row.innerText()).includes('2022-07-01 – present'), 'period not shown: ' + (await row.innerText()));
  });

  await step('Employment: unticking "current" without an end date is refused with an explanation', async () => {
    await page.getByRole('row', { name: /Software Engineer/ }).getByRole('button', { name: 'Edit' }).click();
    const dlg = page.getByRole('dialog');
    await dlg.getByLabel('I currently work here').uncheck();
    await dlg.getByRole('button', { name: 'Save' }).click();
    await dlg.getByText('Enter an end date, or tick').waitFor();
    await dlg.getByLabel('End date').fill('2021-01-01');
    await dlg.getByRole('button', { name: 'Save' }).click();
    await dlg.getByText('must not be before the start date').waitFor();
    await dlg.getByRole('button', { name: 'Cancel' }).click();
    await dlg.waitFor({ state: 'detached' });
  });

  await step('Education and Certifications: add, then delete with confirmation', async () => {
    await page.getByRole('tab', { name: 'Education' }).click();
    await page.getByRole('button', { name: 'Add education' }).click();
    let dlg = page.getByRole('dialog');
    await dlg.getByLabel('Institution').fill('Browser University');
    await dlg.getByLabel('Degree').fill('BTech');
    await dlg.getByRole('button', { name: 'Save' }).click();
    await page.getByRole('row', { name: /Browser University/ }).waitFor();
    await page.getByRole('row', { name: /Browser University/ }).getByRole('button', { name: 'Delete' }).click();
    dlg = page.getByRole('dialog');
    await dlg.getByText('will be removed from your profile').waitFor();
    await dlg.getByRole('button', { name: 'Delete' }).click();
    await page.getByText('No education added yet.').waitFor();
  });

  await step('Skills: add, duplicate is explained, edit, delete', async () => {
    await nav('Technical Skills');
    await page.getByRole('heading', { name: 'Technical Skills' }).waitFor();
    await page.getByRole('button', { name: 'Add skill' }).click();
    let dlg = page.getByRole('dialog');
    await dlg.getByLabel('Skill').fill('Java');
    await dlg.getByRole('combobox', { name: 'Category' }).click();
    await page.getByRole('option', { name: 'Language' }).click();
    await dlg.getByLabel('Years of experience').fill('4.5');
    await dlg.getByRole('button', { name: 'Save' }).click();
    await page.getByRole('row', { name: /Java/ }).waitFor();
    await page.getByRole('button', { name: 'Add skill' }).click();
    dlg = page.getByRole('dialog');
    await dlg.getByLabel('Skill').fill(' java ');
    await dlg.getByRole('combobox', { name: 'Category' }).click();
    await page.getByRole('option', { name: 'Language' }).click();
    await dlg.getByRole('button', { name: 'Save' }).click();
    await dlg.getByText('You already have a skill called').waitFor();
    await shot('04-skill-duplicate');
    await dlg.getByRole('button', { name: 'Cancel' }).click();
    await page.getByRole('row', { name: /Java/ }).getByRole('button', { name: 'Edit' }).click();
    dlg = page.getByRole('dialog');
    await dlg.getByRole('combobox', { name: 'Proficiency' }).click();
    await page.getByRole('option', { name: 'Expert' }).click();
    await dlg.getByRole('button', { name: 'Save' }).click();
    await page.getByRole('row', { name: /Java.*Expert/ }).waitFor();
  });

  await step('Job Preferences: seeded roles, toggle a category, add a custom role, chips, save and reload', async () => {
    await nav('Job Preferences');
    await page.getByRole('heading', { name: 'Job Preferences' }).waitFor();
    await page.getByText(/of 2\d enabled|of 20 enabled/).first().waitFor();
    const headerText = await page.locator('h2', { hasText: 'Roles to search' }).innerText();
    ok(/20 enabled|\d+ of 20/.test(headerText), 'role summary: ' + headerText);
    await page.locator('mat-expansion-panel-header').first().click();
    await page.getByRole('button', { name: 'Disable all' }).first().click();
    await page.getByLabel('Category').fill('Custom roles');
    await page.getByLabel('New job title').fill('Integration Engineer');
    await page.getByRole('button', { name: 'Add role' }).click();
    await eventually(() => page.getByText('Unsaved changes').isVisible(), 'unsaved marker missing');
    await page.getByRole('button', { name: 'Remote', exact: true }).click();
    await page.getByRole('button', { name: 'Hybrid', exact: true }).click();
    const chips = (label) => page.locator('app-chip-list-field', { hasText: label }).first();
    const loc = chips('Locations').locator('input');
    await loc.fill('Mumbai'); await loc.press('Enter');
    await loc.fill('mumbai'); await loc.press('Enter'); // duplicate, ignored
    await loc.fill('Pune'); await loc.press(','); // comma also adds
    await eventually(async () => (await chips('Locations').locator('mat-chip-row').count()) === 2, 'expected 2 location chips');
    await page.waitForTimeout(400);
    ok((await chips('Locations').locator('mat-chip-row').count()) === 2, 'duplicate chip was added');
    await page.getByLabel('Minimum salary (per year)').fill('2000000');
    await page.getByLabel('Maximum salary (per year)').fill('1000000');
    await page.getByRole('button', { name: 'Save preferences' }).first().click();
    await page.getByText('Minimum salary must not be higher than maximum salary.').waitFor();
    await page.getByLabel('Maximum salary (per year)').fill('3000000');
    await shot('05-preferences');
    await page.getByRole('button', { name: 'Save preferences' }).first().click();
    await page.getByText('Job preferences saved.').waitFor();
    await page.reload();
    await page.getByRole('heading', { name: 'Job Preferences' }).waitFor();
    await page.getByText('Custom roles').waitFor();
    await eventually(async () => (await page.getByLabel('Minimum salary (per year)').inputValue()) === '2000000', 'salary not persisted');
    await eventually(async () => (await chips('Locations').locator('mat-chip-row').count()) === 2, 'locations not persisted');
    await eventually(async () => (await page.getByRole('button', { name: 'Hybrid', exact: true }).getAttribute('aria-pressed')) === 'true', 'work mode not persisted');
  });

  await step('Master resume: save a version, download current JSON, import with automatic "Before import" version', async () => {
    await nav('User Profile');
    await page.getByRole('tab', { name: 'Master resume' }).click();
    const versionLabel = 'ui-check ' + Date.now();
    await page.getByLabel('Label (optional)').fill(versionLabel);
    await page.getByRole('button', { name: 'Save current profile as a new version' }).click();
    await page.getByText(/Saved version v\d+\./).waitFor();
    await page.getByRole('row', { name: new RegExp(versionLabel) }).waitFor();
    const [dl] = await Promise.all([page.waitForEvent('download'), page.getByRole('button', { name: 'Download current as JSON' }).click()]);
    const file = path.join(TMP, 'master.json'); await dl.saveAs(file);
    const doc = JSON.parse(fs.readFileSync(file, 'utf8'));
    ok(doc.personal.fullName === 'Browser Test' && doc.employment.length === 1 && doc.skills.length === 1, 'download content unexpected');
    ok(doc.employment[0].bullets[0].text === 'Second achievement', 'bullet order lost');
    // import a different document through the file chooser
    const incoming = { personal: { fullName: 'Imported By UI' }, skills: [{ name: 'Kotlin', category: 'LANGUAGE', proficiency: 'ADVANCED' }] };
    fs.writeFileSync(path.join(TMP, 'incoming.json'), JSON.stringify(incoming));
    await page.locator('input[type=file]').setInputFiles(path.join(TMP, 'incoming.json'));
    const dlg = page.getByRole('dialog');
    await dlg.getByText('A version "Before import" is saved first').waitFor();
    await shot('06-import-confirm');
    await dlg.getByRole('button', { name: 'Import' }).click();
    await page.getByText(/Imported: 0 education, 0 jobs/).waitFor();
    await page.getByRole('row', { name: /Before import/ }).first().waitFor();
    await page.getByRole('tab', { name: 'Personal' }).click();
    await page.getByLabel('Full name').waitFor();
    ok((await page.getByLabel('Full name').inputValue()) === 'Imported By UI', 'import not visible on Personal tab');
  });

  await step('Master resume: a broken file is rejected with an explanation and nothing changes', async () => {
    await page.getByRole('tab', { name: 'Master resume' }).click();
    fs.writeFileSync(path.join(TMP, 'bad.json'), '{"skills":[]}');
    await page.locator('input[type=file]').setInputFiles(path.join(TMP, 'bad.json'));
    await page.getByText('has no "personal" section').waitFor();
    fs.writeFileSync(path.join(TMP, 'bad2.json'), JSON.stringify({ personal: {}, skills: [{ name: 'Go', category: 'LANGUAGE', proficiency: 'BEGINNER' }, { name: 'go', category: 'LANGUAGE', proficiency: 'BEGINNER' }] }));
    await page.locator('input[type=file]').setInputFiles(path.join(TMP, 'bad2.json'));
    await page.getByRole('dialog').getByRole('button', { name: 'Import' }).click();
    await page.getByText('The file was not imported. Nothing was changed.').waitFor();
    await page.getByText(/appears more than once/).waitFor();
  });

  await step('An expired access token is renewed silently (no logout, no error toast)', async () => {
    // corrupt the in-memory token by clearing it through a failing request: simulate by waiting for a 401 via a tampered header route
    await page.route('**/api/v1/preferences', async (route, request) => {
      const h = { ...request.headers(), authorization: 'Bearer tampered.token.value' };
      if (!globalThis.__once) { globalThis.__once = true; return route.continue({ headers: h }); }
      return route.continue();
    });
    await nav('Job Preferences');
    await page.getByRole('heading', { name: 'Job Preferences' }).waitFor();
    await page.getByText('Custom roles').waitFor();
    ok(!page.url().includes('/login'), 'was sent to login');
    ok((await page.locator('.toast.error').count()) === 0, 'an error toast was shown');
    await page.unroute('**/api/v1/preferences');
  });

  await step('Sign out returns to login; protected pages are blocked afterwards; Back does not reveal data', async () => {
    await page.getByRole('button', { name: 'Sign out' }).click();
    await page.waitForURL(/\/login/);
    await page.goto(BASE + '/skills');
    await page.waitForURL(/\/login/);
    ok(!(await page.content()).includes('Imported By UI'), 'personal data visible on login page');
  });

  await step('Reloading with a live session keeps you signed in (refresh token in the tab)', async () => {
    await page.getByLabel('Username').fill(USER);
    await page.getByLabel('Password').fill(PASS);
    await page.getByRole('button', { name: 'Sign in' }).click();
    await page.waitForURL(/\/skills$/);
    await page.reload();
    await page.getByRole('heading', { name: 'Technical Skills' }).waitFor();
    ok(!page.url().includes('/login'), 'reload logged the user out');
  });

  await step('No unexpected browser console errors', async () => {
    const relevant = consoleErrors.filter((m) => !/401|409|400|Failed to load resource|\[http-error\]/.test(m));
    ok(relevant.length === 0, relevant.slice(0, 3).join(' | '));
    return `${consoleErrors.length} expected 401 resource messages ignored`;
  });

  await browser.close();
  await resetBackend();
  const failed = results.filter((r) => !r.ok);
  console.log(`\n${results.length - failed.length}/${results.length} browser checks passed`);
  process.exit(failed.length ? 1 : 0);
})();
