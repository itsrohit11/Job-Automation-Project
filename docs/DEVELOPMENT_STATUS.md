# DEVELOPMENT STATUS

**Current phase:** 4 — AI Analysis (ai-analysis-service + Recommendations screen): **built and verified in the AI workspace (Linux) against a FAKE Anthropic API. The real Anthropic API has NOT been called** (the key slot is blank, as you asked).
**Not yet verified on your Windows laptop** (Docker Desktop, the PowerShell scripts) — see "Your turn" below.
**Last updated:** 2026-12-26

## Summary

| Phase | Status |
|---|---|
| 0 Architecture | Approved 2026-11-01 |
| 1 Infrastructure | Implemented; 16/16 end-to-end checks (re-run after Phase 3); Windows run pending (yours) |
| 2 User & Profile + sign-in + screens | Implemented; 24/24 end-to-end checks (re-run after Phase 3), 15/15 browser checks (re-run); loading your real resume pending (yours) |
| 3 Job Discovery + Scheduler + screens | Implemented; 15/15 checks against **real Greenhouse and Lever boards**, 12/12 fake-board scenarios, 125 Java and 63 Angular unit tests, 16/16 browser checks; Windows run, choosing your companies and confirming the new decisions pending (yours) |
| 4 AI Analysis + Recommendations screen | Implemented; 38 new Java tests (163 in total), 65 Angular tests, **15/15** end-to-end checks against a fake Anthropic API on the real RabbitMQ/MySQL stack; blank-key refusal verified. **Real API untested**; Windows run and your key pending (yours) |
| 5–12 | Not started |

## What exists (additions in Phase 4 in bold)

| Part | Detail |
|---|---|
| `pom.xml` | Maven parent: Spring Boot 4.1.2, Spring Cloud 2025.1.4, Java 21; **jsoup 1.24.1** managed |
| `libs/common-logging`, `common-web`, `common-events` | As before |
| `libs/common-security` | **Now also `ServiceTokenIssuer` (role `SERVICE`) and the rule that `/api/v1/internal/**` accepts only `SERVICE` while every other endpoint needs `ADMIN`** |
| **`libs/common-messaging`** | **Transactional outbox (`OutboxService`, relay with publisher confirms), idempotent consumer, auto-configuration** |
| `services/discovery-server`, `api-gateway`, `skeleton-service` | As before; the gateway now also routes `/api/v1/{jobs,discovery,watchlist,sources}/**` → job-discovery and `/api/v1/schedules/**` → scheduler. Internal endpoints are not routed |
| `services/user-profile-service` | As before, **plus two internal endpoints** (`GET /internal/users/primary`, `GET /internal/users/{id}/preferences`) |
| **`services/job-discovery-service`** | **Port 8082, `job_db` (7 tables). Adapters for Greenhouse, Lever and Lever EU; watchlist; two-stage filters; normalisation to plain text; deduplication by fingerprint; closing of vanished jobs; run history with per-company reasons; `JobDiscovered` / `JobDiscoveryRunFinished` events** |
| **`services/scheduler-service`** | **Port 8090, `scheduler_db`. Time-of-day slots in an IANA zone (default 09:00 and 18:00 IST), exactly-once per slot, catch-up of the latest missed slot, overlap protection, 45-minute timeout, history** |
| **`services/ai-analysis-service`** | **Port 8084, `analysis_db`. Consumes `JobDiscovered` into a database work queue, fetches the job and a minimal profile subset by internal endpoints, asks Claude (default `claude-haiku-5-5`, structured JSON output) to classify skill evidence, seniority, location, red flags and write a summary; the score is computed in code. Verifies skill claims against your profile, enforces the $10/month ledger cap, pauses on auth/billing errors, publishes `JobAnalysisCompleted`. Refuses to start without a real-looking key. REST: `/analyses`, `/analyses/by-job/{id}`, `POST /analyses`, `/analyses/{id}/requeue`, `/ai/usage`, `/ai/status`** |
| **job-discovery / user-profile** | **`JobDiscovered` now carries `userId`; new internal endpoints `GET /internal/jobs/{id}` and `GET /internal/users/{id}/profile-for-analysis`** |
| `docker-compose.yml`, `infra/` | MySQL 8.4 + RabbitMQ 4; **`definitions.json` gained 4 queues (+ DLQs) in Phase 3 and 3 more in Phase 4 (`resume`, `approval`, `notification` `.job-analysis-completed`)** |
| `scripts/` | **`verify-phase4.mjs` (15, fake Anthropic + fake board)**, `verify-phase1.mjs` (16), `verify-phase2.mjs` (24), **`verify-phase3.mjs` (15, real boards), `verify-phase3-scenarios.mjs` (12, fake boards), `verify-ui-phase3.cjs` (16, browser), `lib/phase3-helpers.mjs`**, `verify-ui-phase2.cjs` (15), `generate-secrets.mjs`, `start-services.*` / `stop-services.*` (**now 7 services**, `-SkipSkeleton`, `-SkipAI`), `start-infra.ps1`, `load-env.ps1` |
| `frontend/` | Angular 22 + Material 22. **New real screen in Phase 4: Recommendations (spend meter, filters, ranked list, "Why this score?", "Analyse again"); Job Details has an AI-analysis card.** Earlier: Job Discovery, Job Details, Company Watchlist, Scheduler Configuration, Integration Settings, System Logs, login, Profile, Skills, Job Preferences. **7 screens are still placeholders** |
| Docs | All docs updated for Phase 4 |

Versions that actually ran: as in Phase 1 — Java OpenJDK 21.0.12, Maven 3.9.11, Spring Boot 4.1.2, Spring Cloud 2025.1.4, Flyway 12.4.0, MySQL 8.4.13, RabbitMQ 4.4.0, Docker 29.9.2, Node 22.23.4, Angular 22.2.x, Angular Material 22.2.5 — plus jsoup 1.24.1.

## Actual test results (all executed on the final code; nothing below is assumed)

| Test | Result |
|---|---|
| **Phase 4: Java unit tests** | **ai-analysis-service 38** (ApiKeyGuard 5, Scorer 9, SkillEvidenceChecker 5, AssessmentValidator 6, PromptBuilder 4, ClaudeClient 4 against a local fake HTTP server, BudgetService 5) → **163 in all modules, 0 failed; `mvn install` BUILD SUCCESS** |
| **Phase 4: Angular** | **65 passed** in 13 files; `ng build` OK; screenshot of the Recommendations screen checked, no console errors |
| **`node scripts/verify-phase4.mjs`** (fake Anthropic API + fake job board; refuses to run if the service points at anything but 127.0.0.1) | **15/15** (setup + P1–P14): a strong match scores 90; a posting with injected instructions scores 51 SKIP with 2 unproven skill claims downgraded; a 429 with `retry-after` is retried, invalid JSON is retried, a refusal ends as FAILED/REFUSED; events reach the three consumer queues; filters, sorting and requeue work; a second discovery run creates no duplicate analysis and no extra call; a 401 pauses the worker and it resumes; a $0.0055 cap blocked the next job (spent 0.0048, 8 calls); the ledger matches the configured prices; internal endpoints are unreachable through the gateway; the key and contact data are absent from the logs |
| Blank key | Service exits with code 1 and a clear message |
| `verify-phase3-scenarios.mjs` after Phase 4 | 11/12: S10 (Lever) needs the service started with `APP_SOURCES_LEVER_BASE=http://127.0.0.1:9911/lv/`; test-setup issue, not a product defect |
| Java unit tests Phases 1–3 (`mvn test`, all modules) | common-logging 7, common-web 5, common-events 3, common-security 7, **common-messaging 3**, user-profile-service 40, skeleton-service 8, **job-discovery-service 34, scheduler-service 18** → **125 passed, 0 failed** |
| Angular unit tests (`ng test`) | **63 passed** in 13 files. `ng build` (production) succeeded without warnings: initial download **94.8 kB** (341.6 kB raw); every feature screen loads on demand |
| `node scripts/verify-phase1.mjs` | **16/16**. Earlier runs of the same day gave 5/16 (the skeleton had just started and was not registered in Eureka yet, so the gateway answered 503) and 15/16 (one check, see the defects table) |
| `node scripts/verify-phase2.mjs --yes` | **24/24** |
| `node scripts/verify-phase3.mjs --yes` (real boards: Figma on Greenhouse, Spotify on Lever) | **15/15**. Figma: 145 open jobs read → 14 kept; Spotify: 86 → 2 kept; first run 5 s. The second run found the same jobs, created and changed nothing and took 0.5 s instead of 5.4 s. 16 `JobDiscovered` messages reached each future consumer queue. A slot set 1–2 minutes ahead ran once (lag 12 s). Your data was restored: 0 jobs before, 0 after |
| An earlier real run (Stripe + Spotify, broader filters) | 830 jobs read, 108 matched, 106 new; second run 1.9 s with no changes |
| `node scripts/verify-phase3-scenarios.mjs --yes` (fake boards) | **12/12**: S1–S10 plus setup and cleanup (a job changes / disappears / returns / is re-posted; board down; board empty; every filter reason; one description 404 and one 500; Lever format) |
| Browser check Phase 3 (`verify-ui-phase3.cjs`, headless Chromium, one real board) | **16/16**, passed on the two last consecutive runs. Earlier runs failed 1–2 steps for test-side reasons (table below) |
| Browser check Phase 2 (`verify-ui-phase2.cjs --reset-preferences`) | **15/15** (re-run after Phase 3) |
| Catch-up after downtime (manual, live) | Scheduler stopped across a slot and started again after about 6 minutes → the missed slot ran as **CATCHUP** |
| Event chain (live) | scheduler → RabbitMQ → job-discovery → run → `JobDiscoveryRunFinished` → scheduler history; the correlation id is the same in both services' logs |

### Security checks that were executed against the live system (new in Phase 3)

The new endpoints answer 401 without a token; internal endpoints do not exist through the gateway; a signed-in user's token is refused (403) on an internal endpoint; a service token is accepted on internal endpoints only and refused (403) on `/profile` and `/jobs`; the internal answer contains only `id` and `username`. No JWT secret, password or JWT-shaped string appears in any log file of any service (checked by the script and again by hand after the whole test series). Job descriptions are stored and shown as plain text; the job page was checked for markup and for a safe link (`http(s)`, `rel=noopener`, new tab).
**Only unit-tested, not exercised live:** the 45-minute `TIMED_OUT` of a scheduler request. **Not tested at all:** an answer that arrives after the request was already closed as `TIMED_OUT` (by design it completes the row and replaces `TIMED_OUT`).

### Memory (measured on Linux; your laptop has 8 GB)

| Part | Phase 2 | Phase 3 (right after the full test series) |
|---|---|---|
| Eureka / gateway JVM | 227 / 241 MB | 229 / 246 MB |
| user-profile / job-discovery / scheduler JVM | 345 / — / — MB | 346 / 319 / 345 MB |
| skeleton JVM (demo only) | 321 MB | 315 MB |
| MySQL 8.4 / RabbitMQ 4 | 240 / 152 MB | 271 / 153 MB |
| **Backend total** | **about 1.5 GB** | **about 2.2 GB (1.9 GB without the skeleton)** |

**Phase 4 (measured):** ai-analysis-service JVM about **320 MB** (start flags `-Xmx160m` etc.). With it, the backend without the skeleton is about 2.2 GB (estimate: 1.9 GB + 0.32 GB).

Windows adds the WSL 2 VM, the OS, browser and IDE. Each Java service costs 220–350 MB. The 12-service system is projected at about 3.6 GB for the backend alone (estimate from these figures) — D-21 is closed (keep all services, run only what a task needs; merging reviewed at Phase 6).

### Defects found by this testing and fixed in Phase 3

| Found by | Defect | Fix |
|---|---|---|
| Unit test | The same job listed twice in one run was counted as "updated" | Not counted when the job was created in the current run |
| Unit test | A job that came back after being closed was counted as "updated" in the unchanged-description path | Counted correctly; no new event (scenario S4 checks it) |
| Unit test | HTML lists and paragraphs produced double blank lines in the plain-text description | Line-break helper; tests adjusted |
| Live run | Removing a company left its jobs behind (147 orphans from a test run against an older build) | Delete with `deleteJobs`; the test now proves job count before = after |
| Live run | The test failed with 409 because earlier smoke-test companies were already on the watchlist | The script picks boards that are not on the watchlist |
| First start of the new modules | Start-up failures from stale or missing build output (`common-security` jar in the local Maven repository did not contain the new class) | Rebuild order (`mvn install`); no code change |
| `verify-phase1.mjs` after Phase 3 | The dead-letter check read the main queue's depth from a RabbitMQ statistic that was one sample old (the queue was empty a second later) | Test-side: waits up to 20 s for the queue to drain. The service behaviour was fine |
| Browser check | Four test-side problems: duplicate "Company Watchlist" links (sidebar + page), reading a toggle before the UI updated, clicking the paginator's select (Material covers it with a "touch target" that opens it — a person clicks that), and reading the history's first row before the new row had appeared | Sidebar-scoped navigation; polling; click the overlay; wait for the new row on top. Then 16/16 twice in a row |

The unexplained one-off failure from Phase 1 (one check, ~50 s after a restart) did not recur; its cause is still unidentified.

## Logging verification checklist (Prompt §15.8) — re-checked for Phase 3

| # | Check | Result |
|---|---|---|
| 1 | Logs are generated | ✅ JSON `app.log` / `error.log` for all six services |
| 2 | Log levels work | ⚠ Unchanged since Phase 1; the level override was not exercised again |
| 3 | Exceptions are captured | ✅ 500 test of `verify-phase1.mjs` re-run (16/16) |
| 4 | Correlation IDs propagate | ✅ scheduler → RabbitMQ → job-discovery → back; the same id in both services' logs and on both history rows |
| 5 | External API failures recorded | ✅ board down (scenario S6) is a failed company with a message in the run history and a WARN `Board could not be read` in the log; stored jobs are not closed |
| 6 | RabbitMQ failures traceable | ✅ dead-letter test re-run; an unroutable event is a WARN with the reason, kept in the outbox and retried up to 10 times |
| 7 | Sensitive data masked / absent | ✅ no secret, password or token-shaped string in any log file |
| 8 | Log rotation works | ✅ Unchanged since Phase 1; not re-run |
| 9 | Execution history maintained | ✅ **new:** `discovery_run`, `discovery_run_source`, `schedule_run`, shown in *System Logs* and *Scheduler Configuration* |

## Known limitations and issues

0. **The real Anthropic API has never been called.** Everything was tested against a fake server written from the API documentation. Unconfirmed: that the `anthropic-version` header (default `2023-06-01`, setting `ANTHROPIC_API_VERSION`) and the structured-output request shape are accepted for `claude-haiku-5-5`; real token counts and real cost per analysis (the $0.0006 / $0.012 figures are estimates). The first real call may need a small fix; check *Recommendations* / `GET /ai/status` after pasting the key.
0a. **The ledger is our estimate** from the token counts the API returns and the configurable prices; the Anthropic console is the authority for the bill. Calls made against the fake API stay in the ledger of the *test* database only.
0b. **Consumers of `JobAnalysisCompleted`** (resume, approval, notification) do not exist yet; their three queues collect events. Analyses of jobs deleted later stay in the table.
0c. **Skill evidence check is word matching:** a real skill written differently in your profile (e.g. "K8s" vs "Kubernetes") is downgraded to unverified. Add both spellings to your skills.
1. **Windows is unverified.** All `.ps1` scripts (including `start-services.ps1` / `stop-services.ps1`, now with ai-analysis-service and `-SkipAI`) could not be executed here (no PowerShell); the same steps ran with the Bash scripts and `docker compose`. Expect small fixes on the first run.
2. **You only get jobs from companies on the watchlist, and only if they use Greenhouse, Lever or (since the Workday addition) Workday.** LinkedIn, Naukri, Glassdoor, Indeed and AmbitionBox are not automated (D-03). Job-alert emails are planned, not built. Workday works per company and is not an official API (D-46): verified for Nvidia, Broadcom and Morgan Stanley; Dell, BNY, Cohesity, JP Morgan, Google, Microsoft and Meta are not supported.
3. **Salary, experience years, company size/type, industry and employment type are not used as filters yet** — the boards do not provide them reliably. Everything that passes the role, location, work-mode, exclusion, age and skill filters is kept; judging fit is Phase 4.
4. **"Skills a job should ask for" means at least one** of them must appear in the title or description. A long list is therefore broad, not strict. The Preferences screen now says so.
5. **No real data yet.** The profile is empty; I have not seen your resume. Matching in Phase 4 and tailoring in Phase 6 need it.
6. **Resume file upload/parsing is not built** (JSON import only; see "Your resume").
7. **Descriptions are limited to 150 per company and run** (polite reading). A very large board is completed over the next runs; the run says how many were left.
8. **Duplicates:** the fingerprint is company + title + location. The same opening in two cities is two jobs; two different openings with identical company, title and location are one.
9. **Future consumers:** `company-intelligence.job-discovered` still collects `JobDiscovered` messages with no consumer until Phase 5 (ai-analysis now consumes its queue and tolerates deleted jobs).
10. **Two histories:** "Run discovery now" on the Scheduler screen is recorded in the scheduler history *and* the discovery history; the button on the Job Discovery screen only in the discovery history (D-32).
11. **If the laptop sleeps during a run**, the run is closed as failed on the next start of job-discovery ("interrupted") and the scheduler shows it; the next slot or a manual run repeats it.
12. **No password change / reset** (D-24). **Shared-secret tokens** (D-22). **Refresh token in `sessionStorage`** (D-23).
13. **Browser coverage:** the screens were driven in headless Chromium at 1360×900 only. Not tried: Edge, Firefox, phones, screen readers, keyboard-only use.
14. **UI components have no unit tests of their own** except the Scheduler and Watchlist screens; the rest is covered by the browser checks and the logic by unit tests.
15. Unchanged from earlier phases: Java services run as host jars (D-19), no Loki/Grafana profile, `useSSL=false` on loopback, Eureka registration lag of 15–35 s (the gateway answers 503 meanwhile), no rate limiting at the gateway, `ng serve` is the only way the UI is served, snapshots cannot be deleted.

## Workday source (added after Phase 4)

Built and verified in the AI workspace; **not yet run on your laptop**.

| What | Result |
|---|---|
| `WorkdayAdapter` + parser, scanner and screen changes | 10 new adapter tests + 1 parser test; **45 tests in job-discovery-service, 0 failed**; 65 Angular tests, production build OK |
| `node scripts/verify-workday.mjs --yes` (real Nvidia, Broadcom, Morgan Stanley sites) | **6/6**: Nvidia 243 India jobs read → 58 kept; Broadcom 400 read → 3 kept; Morgan Stanley 84 → 8; 59 jobs inspected, all in India, 13 of them "several places" postings resolved from the details; plain-text descriptions; second run created nothing new |
| `node scripts/verify-phase3.mjs --yes` after the change | **15/15** (Greenhouse and Lever unaffected) |
| `node scripts/add-companies.mjs` (new: adds a starter list) | 18 of 18 boards (3 Workday, 13 Greenhouse, 2 Lever) added from their addresses |

Limits: see D-46 to D-48 and I-30/I-31 in `DECISION_LOG.md`. How to use it: *Company Watchlist → Add a company* and paste the career-page address, or run `node scripts\add-companies.mjs`; then rebuild (`mvn -q install -DskipTests`) and restart the services, and rebuild the screen if you serve it (`npm run build --prefix frontend`).

## UI redesign (2026-12-23)

New Dashboard with live numbers, split-view Recommendations, new palette (light and dark), Inter font, menus without unbuilt screens. Decisions: D-49 to D-53, I-32 and I-33.

| Check | Result |
|---|---|
| `ng test` | **90 passed** in 18 files (69 before) |
| `ng build` (production) | OK, no warnings; first download 141 kB compressed, plus the 48 kB font |
| Click-through in Chrome against a **fake backend** (sample data), served by `scripts/serve-ui.mjs` | 11/11; no console errors; all screens looked at in light and dark, 1440 to 390 px wide |
| AI service switched off (fake backend) | Dashboard and Recommendations say so in place; no error pop-ups |

**Not done:** a run against the real services, and `verify-ui-phase2.cjs` / `verify-ui-phase3.cjs` (the second was adapted to the new menus; syntax checked only). The built screen in `frontend/dist` is already the new one, so `ja start` shows it without `ja update`. The UI from before is in `_to_delete/ui-backup-before-2026-12-23-redesign.tgz`.

## Full re-check before the first git push (2026-12-26)

Run in the AI workspace (Linux) on a new, empty installation. **The Windows scripts were not run in this check.**

| Check | Result |
|---|---|
| `mvn install` | 175 Java tests passed |
| `ng test`, `ng build` | 90 passed; build OK |
| `verify-phase1` / `verify-phase2` / `verify-phase3` (real boards) | 16/16, 24/24, 15/15 |
| `verify-phase3-scenarios`, `verify-phase4` (fake Anthropic API) | 12/12, 15/15 |
| Browser checks of the redesigned screens against the real services | 15/15 and 16/16 |
| `verify-workday` | **2/6:** Nvidia answered HTTP 429 (too many requests) to this workspace. Broadcom did too; Morgan Stanley could be added once and was refused later. It was 6/6 on 2026-12-22 |

Fixed:
- **Opening Skills (or another profile list) on a new installation gave HTTP 500.** Reading tried to create the profile in a read-only transaction. Reads no longer write; the profile is created on the first save. This was in the laptop's log of 2026-11-15.
- **The build failed between 09:00 and 18:00 IST.** One scheduler test depended on the time of day. The scheduler itself was right.
- Spotify's Lever board is empty and Abnormal Security's Greenhouse board is gone: the Phase 3 check now uses Palantir first, and Abnormal Security was removed from the starter list.

Known and not changed:
- Workday sites can limit requests (HTTP 429). That company then fails for the run and is tried again on the next one.
- Two simultaneous first reads of the job preferences on an empty database can give one HTTP 500; a reload fixes it. No screen does this today.
- `npm audit` reports 7 advisories (2 critical), including one for the Vite development server (`npm start`). `ja start` does not use that server.

## Your turn (Windows)

```powershell
cd "A:\Self Projects\Job Automation"
node scripts\generate-secrets.mjs      # only if you have no .env yet; NOTE the admin password it prints
mvn -q install                         # builds libs + services, runs 163 unit tests
.\scripts\start-infra.ps1             # MySQL + RabbitMQ
.\scripts\start-services.ps1          # Eureka, user-profile, job-discovery, scheduler, skeleton, gateway, + ai-analysis only if ANTHROPIC_API_KEY is set   (-SkipSkeleton / -SkipAI save 320 MB each)
node scripts\verify-phase1.mjs         # expect 16/16
node scripts\verify-phase2.mjs         # expect 24/24  (needs an EMPTY profile: run it BEFORE you import your resume)
node scripts\verify-phase3.mjs         # expect 15/15  (needs internet; about 3 minutes; add --yes only if you already use the app)
cd frontend; npm install; npm start    # http://localhost:4200 -> sign in
```
Stop: `.\scripts\stop-services.ps1` then `docker compose down`. If anything fails, paste the output.

**RabbitMQ queues:** the four new queues come from `infra/rabbitmq/definitions.json`, which the one-shot `rabbitmq-init` job imports. The databases `job_db` and `scheduler_db` already exist since Phase 1, so nothing needs wiping. If you already had Phase 2 running and the RabbitMQ console (http://localhost:15672) does not list `job-discovery.job-discovery-requested`, `scheduler.job-discovery-run-finished`, `ai-analysis.job-discovered` and `company-intelligence.job-discovered`, run `docker start -a ja-rabbitmq-init` once (safe to repeat).

### Phase 4: what you do

1. Open `.env` and paste your key after `ANTHROPIC_API_KEY=` (no quotes, no spaces). Leave `CLAUDE_MONTHLY_BUDGET_USD=10`. Never paste the key into a chat or a file in git.
2. Re-run the RabbitMQ init once so the three new queues exist: `docker start -a ja-rabbitmq-init`.
3. `mvn -q install`, then `.\scripts\start-services.ps1`. If the key is blank the script skips ai-analysis-service and says so; if it is present but invalid the service stops with a message.
4. Optional check against the fake API (no money spent, no key needed): see TESTING_GUIDE.md, "Phase 4".
5. Open *Recommendations*. The first real jobs are analysed as soon as discovery finds new ones; **Analyse this job** on *Job Details* forces one. Watch the spend meter after the first few.
6. Analysis needs your profile: import the resume first (below), otherwise jobs wait ("profile empty") instead of using up calls.

## Your resume (next step with you)

Attach your current resume (PDF or DOCX) in a chat and tell me which facts must **not** be used. I will turn it into the import JSON, you read it line by line (every achievement must be something you can defend in an interview), then import it with *User Profile → Master resume → Import from JSON…*. I will not invent or "improve" content. The JSON contains your phone and e-mail: keep it out of git and shared folders.

## Decisions for you

| ID | Question | Recommendation |
|---|---|---|
| D-37…D-45, I-25…I-29 | I decided these in Phase 4 within your delegation — notably the thin REST client instead of the SDK (D-40) — confirm or object | Keep |
| D-26…D-36, I-17…I-24 | I decided these in Phase 3 within your delegation (see `DECISION_LOG.md`) — confirm or object | Keep |
| D-18, D-22, D-23, D-24, I-08…I-16 | Decided in Phase 2 — still waiting for your confirmation | Keep |
| **Companies** | Which companies should be on your watchlist? (Greenhouse / Lever careers pages) | You add them in *Company Watchlist*; I can suggest a starting list if you tell me your target sectors and cities |
| D-13 | Is the laptop awake at 09:00 and 18:00? | The latest missed slot runs on return (within 12 h), so this only affects freshness |
| D-19 | Containerise the Java services now, or keep host jars? | Host jars for now |

## Next phase

You asked for both builds, Java first. Remaining: (1) the n8n + Gemini workflows in `A:\Job Hunt Automation` (WF0, WF2–WF7, blank Gemini key slot), which I start next unless you prefer Java Phase 5 first; (2) Java Phase 5 — Company Intelligence (D-04: review links plus text you paste, summarised by Claude). Phase 6 (resume and cover letter, only for analyses scoring 70 or more) needs your imported resume and your answer on D-20.
