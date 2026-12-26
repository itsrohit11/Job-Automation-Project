# DECISION LOG

_Last updated: 2026-12-23 (UI redesign)._

Only approved decisions are binding. Items marked PENDING have a recommended default but nothing is implemented on them until you confirm (or the phase starts and I ask).

## Approved

| ID | Decision | Approved | Source |
|---|---|---|---|
| A-01 | Stack: Angular, Java Spring Boot microservices, MySQL (database-per-service), RabbitMQ, Anthropic Claude API, Playwright, Spring Cloud Gateway, Eureka, OpenFeign/REST, Spring Security + JWT, Flyway, Swagger/OpenAPI, JUnit 5/Mockito, Docker Compose, local Windows hosting | 2026-11-01 | Prompt §4 |
| A-02 | Ten business services + gateway + discovery as listed in Prompt §5 | 2026-11-01 | Prompt §5 |
| A-03 | Strict phased delivery; verify each phase before proceeding | 2026-11-01 | Prompt §18 |
| A-04 | No submission without individual, version-bound approval + final confirmation | 2026-11-01 | Prompt §5.8, §12 |
| D-01 | Java 21 LTS + Spring Boot 4.1.x + Spring Cloud 2025.1.2 (exact patch versions pinned and tested in Phase 1) | 2026-11-01 ("accept all recommendations") | Phase 0 |
| D-02 | Maven multi-module monorepo | 2026-11-01 | Phase 0 |
| D-03 | Integration reality accepted: no scraping of LinkedIn/Naukri/Glassdoor/Indeed/AmbitionBox; use alert emails, public ATS boards, aggregators, manual-assist links | 2026-11-01 | Phase 0 |
| D-10 | Single-user login, JWT issued by User & Profile service, one ADMIN role, extensible. Built in Phase 2 (details and the signing choice: D-22) | 2026-11-01 | Phase 0 |
| D-12 | Angular screens are built alongside each backend phase (Phase 10 = integration/polish) | 2026-11-01 | Phase 0 |
| D-14 | Logging: JSON log files + DB execution history; Grafana Loki/Alloy/Grafana as an optional Compose profile, off by default | 2026-11-01 | Phase 0 |

## Approved defaults for later phases (asked again only if something changes)

D-03b first source = Greenhouse/Lever boards for your watchlist, then Gmail alert emails (read-only) · D-04 company reviews via link-out + pasted text summarised by Claude · D-05 assisted application mode (visible browser, you confirm) · D-06 persistent browser profile, no stored portal passwords where avoidable · D-07 cheap model for scoring, stronger model for documents, monthly budget cap (**$10/month**, answered in Phase 4 — see D-38), resume generation only when score ≥ 70 (applied in Phase 6) · D-08 official Anthropic Java SDK if compatible · D-09 HTML template → OpenHTMLtoPDF · D-11 keep OpenFeign (verify with Boot 4) · D-15 runs at 09:00 and 18:00 IST · D-16 Gmail SMTP with app password via env var.

## Resolved during Phase 1

| ID | Decision | Date |
|---|---|---|
| D-17 | Java side is built and verified in the AI workspace. Unblocked by setting claude.ai Settings > Capabilities > Code execution > Domain allowlist to **All domains**; Maven Central and Docker registries then worked | 2026-11-02 |
| D-01 (pinned) | Java 21.0.12, Spring Boot **4.1.2**, Spring Cloud **2025.1.4**, MySQL **8.4.13**, RabbitMQ **4.4.0**, Flyway 12.4.0, Hibernate 7.4.13, Angular 22.2.x, Maven 3.9.11 — all ran together in the verification | 2026-11-02 |

### Implementation choices made in Phase 1 (minor; flagged so you can object)

| ID | Choice | Why |
|---|---|---|
| I-01 | JSON logs use Spring Boot's built-in `logstash` structured format plus our `MaskingJsonCustomizer`; no extra logging dependency | One less library to maintain; masking applies to every value |
| I-02 | RabbitMQ topology is imported by a one-shot `rabbitmq-init` job through the management API, not `load_definitions` at boot | At boot, RabbitMQ hung during the import and does not seed the default user when definitions are present; the API import keeps passwords out of committed files |
| I-03 | Retries are in-process (3 attempts, back-off 1 s then 2 s), then dead-letter | Simple and verified; TTL retry queues deferred until a service needs long delays |
| I-04 | Services listen on 127.0.0.1 by default (`BIND_ADDRESS`) | No authentication exists until Phase 2 |
| I-05 | One verification script in Node (`scripts/verify-phase1.mjs`), PowerShell scripts for starting/stopping, Bash equivalents | Node is already installed for Angular; runs the same on Windows and Linux |
| I-06 | `skeleton-service` and `skeleton_db` exist only to prove the platform; they are removed or repurposed later | Walking skeleton approved in Phase 0 |
| I-07 | `mysql:8.4` pulled via Google's Docker Hub mirror in the AI workspace only (Docker Hub rate limit) | Not relevant on your laptop |

## Resolved during Phase 2

These were decided by me on your behalf, within the delegation you gave ("[No preference]" on the JWT and git questions; the UI-library question was left unanswered, so I used my stated recommendation). **Each is reversible; tell me if you disagree and I will change it.**

| ID | Decision | Why / consequence |
|---|---|---|
| D-18 | **Angular Material 22.2.5 + CDK** is the UI library (Material 3 theme, system font, no web-font or icon-font download) | First-party, accessible dialogs/tables/tabs/chips are needed by the next 14 screens. Cost: production build downloads 94 kB initially (340 kB raw); the Profile and Preferences screens load on demand. Alternative: plain SCSS (would mean writing dialogs, tabs and chips ourselves). **Please confirm or object.** |
| D-22 | Login tokens are **JWT signed with HS256 and one shared secret** (`JWT_SECRET`, at least 32 characters, placeholder refused at start). The gateway and every service verify the token with that same secret. Access token 30 min; refresh token 7 days, opaque, single use (rotating), only its SHA-256 stored; reuse of an old refresh token revokes all of the user's tokens | Simple and fully local. **Trade-off:** every service that can verify a token could also forge one, so the secret must reach each service and nowhere else (the start scripts pass it per service). If a service ever runs somewhere less trusted, switch to RS256 (private key only in user-profile-service, public key elsewhere); only `libs/common-security` and the token issuer change |
| D-20 | **No git repository was created or touched.** Nothing in this project runs `git init`, commits or pushes | You answered "[No preference]". Still open as a question for you; recommendation unchanged (own repo in the project folder; `.gitignore` already protects `.env`, logs, and now `master-resume*.json`) |
| D-23 | **Refresh token in `sessionStorage`, access token in memory only** (Angular). A page reload keeps you signed in; closing the tab signs you out | A token in `localStorage` would outlive the browser. An HttpOnly cookie would be safer against script injection but needs CSRF protection and cookie handling in the gateway — heavier than this single-user local app needs today. Revisit before anything is exposed beyond localhost |
| D-24 | The first sign-in account is created **once, on the first start of user-profile-service**, from `APP_ADMIN_USERNAME` / `APP_ADMIN_PASSWORD` (password at least 12 characters, placeholder refused). Changing the `.env` value later does **not** change the stored password. There is no sign-up and no password-reset screen yet | No registration endpoint exists to attack. To reset a password now, recreate `user_db` (`docker compose down -v`) — a "change password" screen is a candidate for a later phase |
| D-25 | The Angular **error toast skips 400 and 409 responses**; the form that sent the data shows them next to the fields (dialogs would hide a toast) | Documented in `http-interceptors.ts`; every Phase 2 form shows server messages inline |

### Implementation choices made in Phase 2 (minor; flagged so you can object)

| ID | Choice | Why |
|---|---|---|
| I-08 | The first read of the preferences creates the **20 roles of the specification in 5 categories**; **Backend Development and Software Engineering are enabled**, the other three categories (AI and Machine Learning, Robotics, Cloud and DevOps) start **disabled** | These are the first two categories of your specification and I assumed they are your focus; everything else is one click to enable. Nothing is searched until Phase 3 anyway. **Tell me if the defaults should differ.** |
| I-09 | A role **title** is unique across categories (not only within one); the UI refuses a duplicate title, the API answers 400 | Keeps the database key simple and matches how later services will look roles up |
| I-10 | The profile tables **are** the master resume. `GET /master-resume` assembles the document live; **snapshots** freeze a copy with a SHA-256. Snapshots cannot be deleted | One place to edit, and a tailored resume can be traced to the exact facts it came from (Phase 6). Cost: a snapshot made by mistake stays (it is small) |
| I-11 | Importing a master resume **replaces the whole profile in one transaction**; the screen saves a "Before import" snapshot first when the profile is not empty | Safest way to load your real resume once; nothing half-imported |
| I-12 | `common-security` is a shared library (JWT decoder, stateless filter chain, JSON 401/403). The gateway has its own reactive equivalent | Servlet and WebFlux stacks need different security code; both verify the same tokens |
| I-13 | Bullet ids are assigned by the server; a client can only choose ids during an import into the emptied profile | A client must never pick the primary key of a new row |
| I-14 | `scripts/generate-secrets.mjs` creates `.env` with random values and never changes a value that is already set | Safe to re-run; prints the admin password once |
| I-15 | `start-services.*` pass each service only the secrets it needs (the gateway never sees database passwords) | Least privilege |
| I-16 | The optional browser check `scripts/verify-ui-phase2.cjs` refuses to run on a profile that has data and needs `--reset-preferences` | It must never erase your real data |

### Scope deferred out of Phase 2 (on purpose)

`standing_answer` (Phase 8) · `GET /internal/profile-for-analysis` (Phase 4, built with its consumer) · `ProfileUpdated` / `PreferencesUpdated` events (see D-35: the outbox exists since Phase 3, but job discovery reads the preferences directly, so no event is needed yet) · change-password and account screens · OpenAPI documents · uploading and parsing a resume file (see "Your resume" in `DEVELOPMENT_STATUS.md`).

## Resolved during Phase 3

You answered "continue" after the Phase 2 report, so I started Phase 3 with the defaults you had already approved (D-03b: Greenhouse/Lever boards for a watchlist you manage; D-15: runs at 09:00 and 18:00 IST) and decided the rest myself, as in Phase 2. **Each is reversible; tell me if you disagree.**

| ID | Decision | Why / consequence |
|---|---|---|
| D-26 | **First source = the public Greenhouse and Lever (incl. Lever EU) job-board APIs** behind a `JobSourceAdapter` interface. You add a company by pasting its board address; the board is checked at that moment and refused if it does not exist (`BOARD_NOT_FOUND`) | Read-only, no login, documented JSON. Nothing is scraped. LinkedIn, Naukri, Glassdoor, Indeed and AmbitionBox stay "not automated" (D-03); alert emails are listed as "planned" in the Integration Settings screen (Workday was added later, see D-46). Consequence: **you only get jobs from companies you put on the watchlist** |
| D-27 | **Two-stage filtering.** Stage 1 uses what the board's list gives (title, location, work mode, excluded companies/titles/keywords, age); only jobs that pass get their description read. Stage 2 checks the description: excluded keywords, age by first-published date, and **at least one** of "skills a job should ask for". Optional skills never exclude, they are recorded | Reading every description of a 150-job board would be slow and unkind to the board. Every rejection is counted by reason (ROLE, LOCATION, WORK_MODE, EXCLUDED_COMPANY, EXCLUDED_TITLE, EXCLUDED_KEYWORD, TOO_OLD, MISSING_SKILL) and shown per company in System Logs. **Not applied in Phase 3:** salary, experience years, company size/type, industry, employment type — boards do not provide them reliably; Phase 4 (AI analysis) judges fit |
| D-28 | **Deduplication key** = SHA-256 of the normalised company + title + location, unique per user. The same posting seen again, or re-posted under a new id, updates the existing job. Each board posting id is kept in `job_listing` | Verified with real boards and the fake-board scenarios (S5). Two genuinely different openings with identical company, title and location collapse into one — acceptable for a single person's search |
| D-29 | **Closing:** a job missing from its board's list is marked `CLOSED` (kept for history) and becomes `ACTIVE` again if it returns. Nothing is closed when the board failed or answered with an empty list | An outage must never wipe your list (scenarios S6, S7) |
| D-30 | **Job text is stored and shown as plain text.** HTML descriptions are converted when they are read (jsoup); the screens never render HTML; links are only `http(s)` and open with `noopener` | Job text is untrusted input (risk R4); it later feeds Claude prompts, where markup and hidden instructions are a hazard |
| D-31 | **Schedule model.** Run times are local times in an IANA zone (default 09:00 and 18:00 `Asia/Kolkata`). Each slot is stored with a unique key, so it runs **at most once**. After the laptop was off, **only the latest missed slot** runs (as `CATCHUP`) if it is at most `catchUpHours` old (default 12). Slots from before the schedule was last edited never run retroactively. A slot at most 5 minutes late is `SCHEDULED`. A request that is not answered within 45 minutes is closed as `TIMED_OUT`. A slot that comes due while a run is open is recorded as `SKIPPED` | Matches §6.5 of the architecture. Verified live: a slot ran exactly once, and after a 6-minute outage of the scheduler the missed slot ran as `CATCHUP` |
| D-32 | **The scheduler and job discovery talk only through events** (`JobDiscoveryRequested` → `JobDiscoveryRunFinished`), so the scheduler has no REST dependency on discovery. The Scheduler screen's "Run discovery now" goes through the scheduler (one history). The Job Discovery screen's button calls job discovery directly (`POST /discovery/runs`), which keeps its own run history | Replaces the "manual trigger via REST" arrow of the Phase 0 diagram. Two entry points, two histories: scheduler history = who asked and when; discovery history = what was read and why |
| D-33 | **Transactional outbox and idempotent consumers are implemented** in the new `libs/common-messaging` (outbox table + relay every 2 s with publisher confirms and up to 10 attempts; `processed_event` marker per consumer and event id). In use by scheduler-service and job-discovery-service | This was the "no transactional outbox" limitation from Phase 1. Event and state change are committed together; consumers ignore a repeated event |
| D-34 | **Service-to-service calls use short-lived service tokens** (role `SERVICE`, minted by `ServiceTokenIssuer` from the same `JWT_SECRET`). `/api/v1/internal/**` accepts only `SERVICE`, is **not routed by the gateway**, and a signed-in user's token is refused there; a service token is refused on every user endpoint (both verified) | Lets job-discovery read your preferences and the scheduler find the user without a sign-in, and keeps those endpoints out of the browser's reach. Same trade-off as D-22 (shared secret) |
| D-35 | **No `ProfileUpdated` / `PreferencesUpdated` events yet.** Job discovery asks user-profile-service for the preferences at the start of each run | Always current, nothing to keep in sync. Events become worthwhile when a consumer must react to a change (probably Phase 4 or 6) |
| D-36 | **Watchlist removal keeps the jobs already found** unless you tick "also delete its jobs". Jobs that stay lose their company link (the database sets it to empty) but remain visible | Matches how a person would expect "stop watching" to behave; the explicit option exists for cleaning up |

### Implementation choices made in Phase 3 (minor; flagged so you can object)

| ID | Choice | Why |
|---|---|---|
| I-17 | Be polite to boards: 250 ms between two description requests to the same board, at most 150 descriptions read per company and run (the rest are left for the next run and the run says so), 5 s connect / 30 s read timeout, 25 MB response cap | Public endpoints, no API key; a limit protects them and us. Only new or changed jobs are read again, so in the live test a second run over two boards took 0.5 s instead of 5.4 s |
| I-18 | Job discovery runs one run at a time per user (`RUN_IN_PROGRESS`, 409). The scheduler never overlaps either (`SKIPPED`) | Two parallel runs would race on the same rows |
| I-19 | One database transaction per company scan: if a company fails half-way, nothing of it is saved and the other companies are unaffected | Verified by scenario S9 (HTTP 500 on a description) |
| I-20 | The `JobDiscovered` event carries ids and a few fields only (no description). Consumers fetch the job by id | Contract rule: payloads are small (EVENT_CONTRACTS.md) |
| I-21 | Two future consumer queues (`ai-analysis.job-discovered`, `company-intelligence.job-discovered`) already exist and **collect events** with no consumer yet (16 per queue from one live test run). Phases 4 and 5 must ignore events whose job has since been deleted | The topology is declared once in `definitions.json`; nothing is lost while those services do not exist |
| I-22 | The default schedule is created on first use for the first enabled user, found through an internal endpoint of user-profile-service | No sign-in is possible from the scheduler's background thread |
| I-23 | Jobs are not shown "per source" in the UI; the company name and a link to the posting on the company's own site are | One source type is enough for a person; the data model (`job_listing`) already keeps the source |
| I-24 | Screens: Job Discovery, Job Details, Company Watchlist, Scheduler Configuration, Integration Settings and System Logs are real; the remaining 8 are still placeholders. The Preferences hint for "Skills a job should ask for" now says a job needs at least one | D-12 (screens alongside each phase) |

## Resolved during Phase 4

You answered the two open questions: **D-21 = keep all microservices and run only what a task needs (decide on merging at Phase 6)** and **D-07 = $10/month**, plus "8 GB RAM and $10 budget". You also said to leave the API key blank. The rest I decided myself; **each is reversible, tell me if you disagree.**

| ID | Decision | Why / consequence |
|---|---|---|
| D-21 | **Closed: option (a).** All microservices stay; `start-services` starts ai-analysis-service only when a key is present. Measured: ai-analysis-service uses about **320 MB** resident with the flags in the start scripts | Merging is revisited at Phase 6 with real numbers for the services that exist by then |
| D-37 | **Key handling.** The Anthropic key is read only from `ANTHROPIC_API_KEY` in `.env` (blank in `.env.example` and in the `.env` the scripts generate). It is never in code, logs, the database or API answers (`/ai/status` shows only the host and whether a key is set). The service **refuses to start** with a blank, placeholder or too-short key and says why | Verified: blank key gives exit code 1 with a clear message; the fake key never appeared in the logs |
| D-38 | **Budget = hard cap of $10 per calendar month (UTC).** Every call is written to the `claude_call` ledger (tokens, cost, outcome). Before each call the worst case (estimated input + the maximum output allowed) is added to the month's spend; if that would pass the cap, the call is **not made** and the job stays waiting. Prices are configurable (`CLAUDE_*_USD_PER_MTOK`) because they are not read from the API | Verified with a $0.0055 cap: it blocked the next job after 8 calls. The ledger is our own estimate from the token counts the API returns; the Anthropic console remains the authority for the bill |
| D-39 | **Default model `claude-haiku-5-5`** (about $0.10 / $0.50 per million tokens in/out as configured). Expected cost: roughly **$0.0006 per analysis** on Haiku, about $0.012 on Sonnet 5.5 (estimates from typical sizes, not measured against the real API). At that rate $10 covers many thousands of Haiku analyses | Scoring is a cheap task (D-07). Change with `CLAUDE_MODEL` |
| D-40 | **Thin REST client instead of the Anthropic Java SDK** (deviation from D-08, which said "if compatible"). One endpoint (`POST /v1/messages`), headers `x-api-key` and `anthropic-version` (default `2023-06-01`, configurable) | SDK compatibility with Spring Boot 4 / Jackson 3 was **not evaluated**; a 150-line client is easy to test with a fake server. Can be swapped later behind `ClaudeClient` |
| D-41 | **Structured outputs, not forced tool use.** The request asks for JSON matching a schema (`output_config.format`); every field is required. The schema cannot express ranges, so ranges and enums are checked in our code. No tools are offered to the model at all | A model with no tools cannot trigger actions (§6.3). A reply that is not valid JSON is retried; a `refusal` or `max_tokens` stop ends the job as FAILED (REFUSED / TRUNCATED) |
| D-42 | **The score is computed in code, not by the model.** The model only classifies (per skill: STRONG / PARTIAL / NONE evidence, seniority fit, location fit, red flags, summary). Points: required skills 60, nice-to-have 10, seniority × experience 20, location 10, minus 4 per red flag (max 12). **75+ = STRONG_MATCH, 55–74 = CONSIDER, below = SKIP.** (D-07's "resume only when score ≥ 70" is applied in Phase 6, not here) | The same input always gives the same score, and the arithmetic can be unit-tested (9 tests). Thresholds are configurable |
| D-43 | **Evidence check (anti-hallucination).** A claim that you have a skill (STRONG/PARTIAL) is kept only if that skill, as a whole word, appears in your profile text; otherwise it is downgraded to NONE and marked unverified | Verified with the injection scenario: 2 unproven claims were downgraded and the score fell to 51 (SKIP) |
| D-44 | **Prompt-injection controls.** The posting goes inside `<job_posting>` and the system prompt declares it untrusted data; look-alike tags are replaced, control characters removed, text cut at 12,000 characters; the answer is validated (enums, sizes, `<` and `>` removed). Only job text and a minimal profile subset are sent: **no name, e-mail, phone, links or employer names** | Privacy and risk R4. Verified: the key and contact data never appeared in the service logs (the prompt content itself is built only from the minimal subset, covered by PromptBuilder tests) |
| D-45 | **Worker behaviour.** One job at a time from the `job_analysis` table (up to 25 per poll). Errors are classified: 401/403 or "credit balance" pauses the worker (you must fix the key or balance; it retries after the pause); 429/529 pause up to 5 minutes (honours `retry-after`); other failures retry with back-off, then FAILED. An empty profile defers the job one hour without using an attempt | Verified with the fake API: 429, invalid JSON, refusal, 401 and budget stop |

### Implementation choices made in Phase 4 (minor; flagged so you can object)

| ID | Choice | Why |
|---|---|---|
| I-25 | `JobDiscovered` gained an optional `userId` (schema v1, additive). New internal endpoints: `GET /api/v1/internal/jobs/{id}` (job-discovery) and `GET /api/v1/internal/users/{userId}/profile-for-analysis` (user-profile). Neither is routed by the gateway | The analysis needs the description and a minimal profile; the event stays small (I-20) |
| I-26 | Consumer queues for the next consumers (`resume`, `approval`, `notification` `.job-analysis-completed`, each with a `.dlq`) were added now to `definitions.json`. **You must re-run `docker start -a ja-rabbitmq-init`** once. They collect events until those services exist | Same approach as I-21 |
| I-27 | `verify-phase3*.mjs` now count `JobDiscovered` events on the `company-intelligence` queue, because the `ai-analysis` queue now has a consumer | Otherwise the counts would read 0 once analysis runs |
| I-28 | The Recommendations screen is real (spend meter, filters, ranked list, "Why this score?", "Analyse again") and Job Details has an AI-analysis card. **7 screens are still placeholders** | D-12 |
| I-29 | Analyses of jobs that were later deleted stay in the table; test calls made against the fake API stay in the ledger of the test database (not yours) | Cheap, harmless; cleaning can be added if you want it |

## Added after Phase 4: Workday source

| ID | Decision | Why / consequence |
|---|---|---|
| D-46 | **Workday career sites are a source** (`WORKDAY`), added by pasting the career-page address, e.g. `https://nvidia.wd5.myworkdayjobs.com/NVIDIAExternalCareerSite`. The board name is `tenant:pod:site`. It reads the public job search the career page itself uses (read-only, no login); it is **not a documented API**, so a company can break it. Each company is added only after its site answered | Verified live against Nvidia, Broadcom and Morgan Stanley (`verify-workday.mjs`). Dell, BNY and Cohesity are not supported yet: Dell's search refused the request, BNY is said to use Eightfold, Cohesity's site could not be found. Applying through Workday stays a Phase 8 matter |
| D-47 | **Only India jobs are requested** from a Workday site when the site has a country filter (`app.sources.workday-country`, default India; blank = all countries). A site without such a filter (Broadcom) is read in full, up to 1000 postings (`app.sources.workday-max-jobs`), and your location wishes decide | Many sites list the world (Nvidia 2000, Morgan Stanley 1179); India alone is 243 and 84. Your own location wishes still apply: use city names too (Bengaluru, Pune, ...) because Broadcom writes "IND-Bangalore ..." |
| D-48 | **A posting that only says "3 Locations" is judged by its real places.** A location wish does not reject it from the list; the details are read and the place rules are applied again (`JobSourceAdapter.locationNeedsDetail`) | Otherwise most multi-city postings would be lost. Costs one detail request per such posting, within the 150 per company and run limit |

### Implementation choices (Workday; minor)

| ID | Choice | Why |
|---|---|---|
| I-30 | The job id is the requisition number (e.g. `JR2016426`); a posting is "unchanged" while it stays listed (Workday gives no update time), so **an edited description of an already stored job is not re-read**. The posting date is the posting's start date | Simple and stable; re-reading on a timer can be added |
| I-31 | Workday is read with POST (a new `BoardFetcher.post`); HTTP 422 and 404 both mean "no such board". The host is always `tenant.podN.myworkdayjobs.com` built from three validated parts | A watchlist entry cannot make the service call another address |

## Git (2026-12-26)

| ID | Decision | Why / consequence |
|---|---|---|
| D-20 | **The project folder is its own git repository** (branch `main`). `.env`, `master-resume*.json`, `logs/`, build output and `_to_delete/` are ignored | You asked for the project to be pushed. This was the recommended option |

## UI redesign (2026-12-23)

| ID | Decision | Why / consequence |
|---|---|---|
| D-49 | **The frontend stays Angular.** A rebuild in React was considered and dropped by you | A new look did not need another framework; the backend is already Spring Boot |
| D-50 | **New look:** one corporate blue, cool greys, green/amber/red only for meaning, light and dark. The font **Inter** is stored in `frontend/public/fonts` (SIL OFL) and served by the app, which replaces the "system font" part of D-18 | Still works offline. Costs one 48 kB font file on the first visit |
| D-51 | **Screens that are not built yet are not in the menus** (`NAV_FEATURES` in `feature-registry.ts`). Their addresses still answer with an explanation; set `implemented: true` to bring one back. Job Details has no menu entry: a job is opened from a list | Seven "coming later" entries made the app look unfinished |
| D-52 | **Recommendations is a split view** (list left, job right, `?job=<id>` in the address). The right side is `shared/job-panel.ts`, also used by Job Details | One place to read and decide; Back, reload and bookmarks work |
| D-53 | **Shortlist and Skip are stored in the browser only** (`localStorage`, key `ja.jobMarks`) | The backend has no place for them yet. They do not follow you to another browser. They should move to the server with the Approval Center (Phase 7) |

| ID | Choice | Why |
|---|---|---|
| I-32 | Place and work mode in the Recommendations list are joined in the browser from `/jobs` (at most the newest 500 jobs); search, "Remote or hybrid" and "Last 24 hours" filter the loaded rows (100 at a time) | `/analyses` returns no place, work mode or text search. If the list grows into the hundreds, add these to the service |
| I-33 | Every Dashboard number comes from an existing endpoint; one that cannot be read shows a dash, never a zero | A zero would be a false statement |

## PENDING

| ID | Question | Status |
|---|---|---|
| D-13 | Laptop RAM, and is it awake at the two daily run times? | **RAM answered: 8 GB** (2026-11-02). Still open: is the laptop awake at 09:00 and 18:00? Built in Phase 3: if it was off or asleep, the **latest** missed slot runs once when the scheduler is back (within 12 hours); older missed slots are not replayed. So the answer only decides how fresh the list is at the time you look |
| D-19 | Run the Java services as containers in Docker Compose now, or keep them as host jars until later? | Not decided. Recommendation: keep host jars for now (faster rebuilds; the application-automation service must run natively anyway for the visible browser) and add Dockerfiles and a Compose profile in a later phase |
