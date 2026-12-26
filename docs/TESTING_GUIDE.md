# TESTING GUIDE

_Counts on 2026-12-26: 175 Java and 90 Angular unit tests. The table below is from Phase 3; phase sections list later checks._

## Layers

| Layer | Tool | Where | Run | Count (Phase 3) |
|---|---|---|---|---|
| Java unit tests | JUnit 5, AssertJ, Mockito | `libs/*/src/test`, `services/*/src/test` | `mvn -q install` (or `mvn test`) | 125 |
| Angular unit tests | Vitest via `ng test` | `frontend/src/**/*.spec.ts` | `cd frontend; npm test -- --watch=false` | 63 |
| End-to-end, Phase 1 (running system) | Node script, no dependencies | `scripts/verify-phase1.mjs` | `node scripts/verify-phase1.mjs` | 16 checks |
| End-to-end, Phase 2 (running system) | Node script, no dependencies | `scripts/verify-phase2.mjs` | `node scripts/verify-phase2.mjs` | 24 checks |
| End-to-end, Phase 3, **real job boards** (running system) | Node script | `scripts/verify-phase3.mjs` | `node scripts/verify-phase3.mjs [--yes]` | 15 checks |
| End-to-end, Phase 3, **fake job boards** (running system started in test mode) | Node script with a built-in fake board server | `scripts/verify-phase3-scenarios.mjs` | see below | 12 checks |
| Browser check of the Phase 2 screens (optional) | Playwright + headless Chromium | `scripts/verify-ui-phase2.cjs` | see below | 15 checks |
| Browser check of the Phase 3 screens (optional) | Playwright + headless Chromium | `scripts/verify-ui-phase3.cjs` | see below | 16 checks |

Rule: a result is only recorded in `DEVELOPMENT_STATUS.md` after it was actually executed. Unit tests use mocks and plain objects; anything that touches MySQL, RabbitMQ, Eureka or the gateway is covered by the end-to-end scripts (Testcontainers-style integration tests can be added when a service has more business logic).

Java unit tests per module: common-logging 7, common-web 5, common-events 3, common-security 7, **common-messaging 3, job-discovery-service 34, scheduler-service 18**, user-profile-service 40, skeleton-service 8 (the gateway and Eureka have none; they are covered by the end-to-end scripts).

## Phase 1 end-to-end script (`verify-phase1.mjs`, 16 checks)

1. RabbitMQ topology: exchanges, queues, dead-letter wiring, bindings.
2. Eureka: gateway, skeleton and user-profile service registered and UP.
3. Gateway health (the Angular dashboard's poll).
4. Sign-in through the gateway; routing; a supplied correlation id is kept and returned exactly once; one is generated when absent.
5. Event round trip: create → publish → consume → `PROCESSED`, correlation id preserved.
6. Standard error bodies: 400 validation, 400 malformed JSON, 404.
7. Failure path: retry, then dead-letter (DLQ +1, main queue empty, record stays `PENDING`). The main-queue check waits up to 20 s for the queue to drain: the RabbitMQ management API samples each queue separately, and one run failed because it compared two samples taken at different moments (the queue was empty a second later).
8. Unexpected exception: 500 with a generic message; stack trace only in `error.log`.
9. External failure: 502 and an ERROR record naming the target.
10. Secret masking in the log file.
11. One trace id across gateway, service and consumer.
12. Structured JSON log files exist for every service.

## Phase 2 end-to-end script (`verify-phase2.mjs`, 24 checks)

**Safety:** it writes and replaces profile data. It refuses to run when your profile already has data; `--yes` backs your data up to `logs/verify-backup-<time>.json`, runs, then restores it. The test creates two master-resume snapshots labelled `verify-phase2`; snapshots are immutable by design and stay.

| Area | Checks |
|---|---|
| Authentication | no token → 401 in the standard body on five protected URLs; garbage, tampered and `alg=none` tokens rejected; the service refuses tokens when called directly on port 8081; wrong password and unknown user give the **same** 401; token claims (HS256, issuer, ADMIN, 30 min); `/auth/me`; refresh rotates and reusing an old token revokes the family; logout revokes |
| Profile | save and read back (trim, blank → null); bad e-mail / `javascript:` link / notice period → 400 with details |
| Sections | education (server-assigned id, update, delete, 404, date rule); employment (bullet ids survive edit and reorder, current / end-date rules); projects and certifications; skills (duplicate in any case → 409, bad enum → 400) |
| Master resume | assembled with stable ids; snapshots numbered, old snapshot keeps its content, hash differs; import replaces everything and keeps ids; an invalid import changes nothing |
| Preferences | first read seeds 20 roles; replace with dedupe and upper-cased work modes; validation errors |
| Logging | correlation id and trace id from gateway to service; **password, JWT secret, BCrypt hashes and every token seen are absent from all logs** |

Not in the script but executed once (results in `DEVELOPMENT_STATUS.md`): data and refresh tokens survive a restart of user-profile-service; `generate-secrets.mjs` from scratch, re-run, upgrade of a Phase 1 `.env` and placeholder replacement; the same role title under two categories → 400 and nothing changed.

## Phase 3 end-to-end script on real boards (`verify-phase3.mjs`, 15 checks)

Needs internet access, takes about 2–3 minutes and reads each board politely. It adds one Greenhouse and one Lever company (the first of a short list that is **not already on your watchlist**: Figma, Reddit, Airbnb, Pinterest, Stripe / Palantir, Spotify), runs discovery for a "Software Engineer" role and deletes the companies and their jobs afterwards.

**Safety:** it refuses to run when your watchlist or job list already holds data. With `--yes` it disables your watchlist entries for the test, replaces your preferences and schedule with test values, and puts all of them back; it also checks that the job count is the same as before. Run history entries it creates stay (history is permanent). Events for the test jobs stay in the two future consumer queues.

| Area | Checks |
|---|---|
| Security | the new endpoints need a token; internal endpoints are not reachable through the gateway; a user token is refused on them (403); a service token works on internal endpoints only and is refused on `/profile` and `/jobs` |
| Sources | the source list says what is automated, planned and not automated |
| Watchlist | bad input is refused and nothing is saved (foreign address, path tricks in the name, unknown board); a real Greenhouse and a real Lever company are added from pasted addresses; a duplicate is refused |
| Runs | a run without enabled roles does nothing and says why (`SKIPPED`); a real run reads both boards, keeps only the chosen role and refuses a parallel run; the second run finds the same jobs, creates and changes nothing, and is much faster |
| Stored jobs | only the chosen role, plain-text descriptions (no markup), links back to the board, filters, sort and paging work |
| Events | every new job produced exactly one `JobDiscovered` message; the run result reached the scheduler by event |
| Scheduler | default 09:00 and 18:00 `Asia/Kolkata`; invalid changes refused; "run now" → request → run → answer into the history, a parallel request refused; a slot set 1–2 minutes ahead runs **exactly once** |
| Logging | the scheduler's correlation id appears in the scheduler and job-discovery logs; no secret or token in any log (checked again here for JWT secret, database and admin passwords) |
| Cleanup | test companies and jobs are gone; your watchlist, preferences and schedule are back |

## Phase 4 end-to-end script with a FAKE Anthropic API (`verify-phase4.mjs`, 15 checks)

**No real API call and no key are needed.** The script starts a fake job board (port 9911) and a fake Anthropic server (port 9912) that returns scripted answers (a strong match, a posting with injected instructions, a 429 with `retry-after`, invalid JSON, a refusal, a 401). Start the services with the variables listed at the top of the script (`ANTHROPIC_API_KEY=<fake>`, `ANTHROPIC_BASE_URL=http://127.0.0.1:9912`, `CLAUDE_MONTHLY_BUDGET_USD=0.0055`, short back-off and poll times, `SKIP_SKELETON=1`), then run `node scripts/verify-phase4.mjs --yes`. It **refuses to run unless `GET /ai/status` shows an `apiHost` starting with 127.0.0.1**, so it can never spend real money. Afterwards restart the services without those variables.

**Side effects:** like the Phase 3 scripts it disables your watchlist entries and replaces your preferences for the test and puts them back (hence `--yes`). The fake spend (about half a cent) stays in the AI ledger for the current month: use a throw-away database or accept it.

| Area | Checks |
|---|---|
| Scoring | a strong posting scores 90 (STRONG_MATCH); the ranking and the score parts are stored |
| Injection | a posting that tells the model to ignore its rules and invent skills: 2 unproven skill claims are downgraded, the score is 51 (SKIP) |
| Error handling | 429 with `retry-after` is retried; invalid JSON is retried; a refusal ends FAILED / REFUSED |
| Events | `JobAnalysisCompleted` reaches the resume, approval and notification queues |
| REST | filters, sorting, by-job lookup and requeue |
| Idempotency | a second discovery run creates no second analysis and no extra call |
| Pause | a 401 pauses the worker, which resumes after the pause |
| Budget | with a cap of $0.0055 the next job is not sent (spent 0.0048, 8 calls); the ledger equals tokens × configured prices |
| Security | internal endpoints are not reachable through the gateway |
| Logging | the key and the contact details of the profile are absent from all logs |

Also executed once by hand: the service started with a **blank key** exits with code 1 and a message. Unit tests (38 in ai-analysis-service) cover the key guard, scoring arithmetic, the evidence check, response validation, prompt building (including delimiter look-alikes and the minimal profile), the HTTP client against a local fake server (headers, body shape, error classes) and the budget arithmetic. **No test has called the real Anthropic API.**

If you run `verify-phase3-scenarios.mjs` with ai-analysis running, scenario S10 (Lever) needs the services started with `APP_SOURCES_LEVER_BASE=http://127.0.0.1:9911/lv/`.

## Phase 3 scenario tests with fake boards (`verify-phase3-scenarios.mjs`, 12 checks)

Real boards cannot produce "a job changes", "a job disappears", "the board is down" on demand, so this script starts a **fake Greenhouse/Lever server** on port 9911 and the service is pointed at it. Start job-discovery with these variables first (Bash; the PowerShell equivalent is in the script header), run the script, then restart the services **without** them to read the real boards again:

```bash
APP_SOURCES_GREENHOUSE_BASE=http://127.0.0.1:9911/gh/ APP_SOURCES_LEVER_BASE=http://127.0.0.1:9911/lv/ \
APP_DISCOVERY_DETAIL_DELAY=0ms SKIP_SKELETON=1 ./scripts/start-services.sh
node scripts/verify-phase3-scenarios.mjs --yes
```

| Scenario | What it proves |
|---|---|
| Setup | the service really reads the fake board (if it was not started with the test variables this check fails; see the script header) |
| S1 | new jobs: only the chosen role is kept, the rest is counted by reason; text is plain; work mode is read |
| S2 | unchanged board: nothing new or updated, and no description is read again |
| S3 | one job changes: only that job is read again and updated; its id and first-seen date stay |
| S4 | a job disappears: it is closed and kept; when it returns it is open again with **no new event** |
| S5 | the same job re-posted under a new id is not stored twice |
| S6 | board down: the run fails visibly, stored jobs are **not** closed, and the next run recovers by itself |
| S7 | board answers with an empty list: treated as suspicious, nothing is closed |
| S8 | every filter rejects for its own reason and the reasons are counted |
| S9 | one description missing (404): that job is skipped; a server error (500): that company fails and nothing of it is saved |
| S10 | Lever: description arrives with the list, work mode from `workplaceType`, several locations are joined |
| Cleanup | fake companies and jobs are gone |

## Phase 3 checks that are executed by hand (results in `DEVELOPMENT_STATUS.md`)

- **Catch-up after downtime:** stop scheduler-service across a slot, start it again after about 6 minutes → the missed slot ran, labelled `CATCHUP` (the on-time window is 5 minutes).
- **Registry lag:** after restarting a service, the gateway keeps answering 503 for up to about a minute (Eureka). Wait until `GET /api/v1/schedules` (or the service's route) answers 200 before running an end-to-end script.

## Browser check of the Phase 2 screens (`scripts/verify-ui-phase2.cjs`, optional)

Drives the real Angular screens in headless Chromium against the running system: sign-in redirect and wrong password; field errors; Profile (personal, employment with reordered achievements, education delete confirmation); Skills (duplicate explained); Preferences (toggle, add role, chips, validation, save, reload); master-resume save version, download, import with the automatic "Before import" version and rejection of broken files; silent token renewal; sign out and blocked pages; reload keeps the session; no unexpected console errors.

```powershell
npm i -g playwright; npx playwright install chromium     # once
cd frontend; npm start                                    # in another window (dev server on :4200)
node scripts\verify-ui-phase2.cjs --reset-preferences     # needs an EMPTY profile; resets preferences; docker must be running
```
It empties the profile and clears the preference tables (through `docker exec ja-mysql`) before and after the run. It refuses to run if your profile contains data. Screenshots go to `logs\ui-check\`. **Not installed by `npm install`** — Playwright is deliberately not a dependency of the app.

## Browser check of the Phase 3 screens (`scripts/verify-ui-phase3.cjs`, optional)

Drives Job Discovery, Job Details, Company Watchlist, Scheduler Configuration, Integration Settings and System Logs in headless Chromium against the running system and **one real Greenhouse board**: the empty states; the add-company dialog (empty input, foreign address, unknown board named in the message, a real board); edit and switch off/on; "Run discovery now" with progress and a result toast; search, status filter, sort and paging; the job page (plain text, safe link with `noopener`, way back; unknown id explained); the schedule (defaults 09:00 / 18:00 IST, edit, invalid zone explained, persists after reload); the scheduler's own "Run discovery now" appearing in the history and ending `Succeeded`; the honest source list; the run details with the reasons jobs were left out; deleting a company together with its jobs; no unexpected console errors.

```powershell
cd frontend; npm start                          # dev server on :4200, in another window
node scripts\verify-ui-phase3.cjs               # needs a FRESH installation (empty watchlist, no jobs); restores your preferences and schedule
```
Playwright is needed as for the Phase 2 check. Screenshots go to `logs\ui-check\`.

## Manual checks that are not scripted (done once in Phase 1, results in `DEVELOPMENT_STATUS.md`)

- MySQL outage and recovery.
- Unroutable event (binding removed) logged at ERROR.
- Log rotation and the total-size cap (start a service with `LOG_MAX_FILE_SIZE=40KB LOG_TOTAL_SIZE_CAP=200KB` and send ~5000 requests).
- Per-service database isolation (`SHOW DATABASES` as a service user).
- Idempotency: the same event published twice through the RabbitMQ management API is processed once.

## Adding tests in later phases

- Each service gets unit tests for domain rules and use cases, and a section in a `verify-phaseN.mjs` script for its REST and event contracts.
- Every defect found gets a regression test first (examples: `createRequestAcceptsAMissingOptionalFailFlag`; the nested-repository start-up failure that mocks could not catch is covered by the end-to-end run, because a unit test with mocks never builds the Spring context).
- Browser tests must **wait** for the UI to update (poll), not read the DOM right after a click: several intermittent Phase 2 test failures were this race, not application defects (the script now polls and passed 5 repeat runs in a row).
- Phase 3 repeated that lesson in three more places, all test-side: (1) the page-size select of Angular Material's paginator is covered by a transparent "touch target" that opens it, so a test (like a person) must click the overlay; (2) a history table already holds earlier rows, so a test must wait until its **own new row** is on top instead of reading `first()` right after the click; (3) a status read from a monitoring API (queue depth) can lag a second behind another one. When a browser check fails, first look at the Playwright call log: it names the element that intercepts the click.
- Scripts that create data must clean up after themselves **and prove it** (job count before = after); a first version of the Phase 3 script left 147 orphan jobs behind because the service it ran against still had the old delete behaviour.
