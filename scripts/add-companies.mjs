#!/usr/bin/env node
/**
 * Adds companies to the watchlist from a list, so you do not have to paste each address in the screen.
 *
 *   node scripts/add-companies.mjs                       # adds the starter list below
 *   node scripts/add-companies.mjs my-companies.txt      # or your own file: one "Name | career-page address" per line
 *
 * Each company is only added after its board answered (the same check as in the screen). Companies already on the
 * watchlist are left alone. Nothing is ever removed. The services must be running.
 */
import { readFileSync } from 'node:fs';
import { GATEWAY, http, login } from './lib/verify-common.mjs';

const STARTER = `
Nvidia | https://nvidia.wd5.myworkdayjobs.com/NVIDIAExternalCareerSite
Broadcom (includes Symantec) | https://broadcom.wd1.myworkdayjobs.com/External_Career
Morgan Stanley | https://ms.wd5.myworkdayjobs.com/External
Okta | https://boards.greenhouse.io/okta
Databricks | https://boards.greenhouse.io/databricks
GitLab | https://boards.greenhouse.io/gitlab
Stripe | https://boards.greenhouse.io/stripe
Rubrik | https://boards.greenhouse.io/rubrik
Druva | https://boards.greenhouse.io/druva
BitGo | https://boards.greenhouse.io/bitgo
Adyen | https://boards.greenhouse.io/adyen
Zscaler | https://boards.greenhouse.io/zscaler
MongoDB | https://boards.greenhouse.io/mongodb
Pure Storage | https://boards.greenhouse.io/purestorage
Commvault | https://boards.greenhouse.io/commvault
Paytm | https://jobs.lever.co/paytm
Zeta | https://jobs.lever.co/zeta
`;

const file = process.argv[2];
const text = file ? readFileSync(file, 'utf8') : STARTER;
const entries = text
  .split(/\r?\n/)
  .map((l) => l.trim())
  .filter((l) => l && !l.startsWith('#') && l.includes('|'))
  .map((l) => {
    const i = l.indexOf('|');
    return { name: l.slice(0, i).trim(), boardUrl: l.slice(i + 1).trim() };
  });

await login();
const counts = { added: 0, already: 0, failed: 0 };
for (const e of entries) {
  const r = await http(`${GATEWAY}/api/v1/watchlist`, { method: 'POST', body: e });
  if (r.status === 201) {
    counts.added++;
    console.log(`added    ${e.name} (${r.json.sourceLabel}, ${r.json.lastJobCount} open jobs on the board)`);
  } else if (r.status === 409) {
    counts.already++;
    console.log(`already  ${e.name}`);
  } else {
    counts.failed++;
    console.log(`FAILED   ${e.name}: ${r.json?.message ?? r.text.slice(0, 120)}`);
  }
}
console.log(`\n${counts.added} added, ${counts.already} already on the list, ${counts.failed} failed.`);
process.exit(counts.failed ? 1 : 0);
