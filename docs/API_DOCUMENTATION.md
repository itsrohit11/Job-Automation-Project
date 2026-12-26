# API CONTRACTS

**Status:** the *User & Profile* contracts (Phase 2) and the *Job Discovery* and *Scheduler* contracts (Phase 3) below are **implemented and verified**: `verify-phase2.mjs` (24 checks), `verify-phase3.mjs` (15 checks against real job boards) and `verify-phase3-scenarios.mjs` (12 checks with fake boards), plus unit tests. Everything from "AI Analysis" onward is still the Phase 0 proposal and may change when its phase is built.

All calls go through the gateway at `http://localhost:8080/api/v1/...` with `Authorization: Bearer <access token>`. Only `POST /auth/login`, `/auth/refresh` and `/auth/logout` and `/actuator/health` are public. Every service checks the token itself as well, so calling a service port directly is protected too (verified for 8081; Phase 3 services use the same library). User endpoints need the `ADMIN` role; `/api/v1/internal/**` needs the `SERVICE` role and is **not routed by the gateway** (see "Internal endpoints"). Each service will also publish OpenAPI at `/v3/api-docs` (not built yet).

**Standard error body** (every service): `{ "timestamp", "status", "error", "code", "message", "path", "correlationId", "details": [] }`. `details` lists one message per problem for validation errors, e.g. `"email: must be a well-formed email address"`.
**Correlation:** send `X-Correlation-Id` (a UUID) or the gateway creates one; it is returned in the response header and the error body.
**Pagination:** `?page=&size=&sort=field,dir`; lists answer `{ items, page, size, totalItems, totalPages }` (page starts at 0). **Idempotency:** mutating POSTs that trigger external effects accept `Idempotency-Key` (first used in Phase 8).

## Error codes (Phases 2–4)

| HTTP | `code` | When |
|---|---|---|
| 400 | `VALIDATION_FAILED` | Bad or missing field, malformed JSON, import file rejected (nothing is changed). See `details` |
| 401 | `UNAUTHORIZED` | No token, expired, tampered, wrong issuer, `alg=none` |
| 401 | `INVALID_CREDENTIALS` | Wrong username **or** password (the same answer for an unknown user, so usernames cannot be probed) |
| 401 | `INVALID_REFRESH_TOKEN` / `REFRESH_TOKEN_EXPIRED` | Unknown or expired refresh token |
| 401 | `REFRESH_TOKEN_REUSED` | A used refresh token was presented again: every refresh token of that user is revoked, sign in again |
| 404 | `PROFILE_ITEM_NOT_FOUND` / `SNAPSHOT_NOT_FOUND` | Id does not exist **in your profile** |
| 409 | `DUPLICATE_SKILL` | A skill with that name (any letter case) already exists |
| 429 | `ACCOUNT_LOCKED` | 5 failed sign-ins in a row lock the account for 15 minutes |
| 500 | `SNAPSHOT_CORRUPT` | A stored snapshot no longer matches its SHA-256 |
| 404 | `JOB_NOT_FOUND` / `RUN_NOT_FOUND` / `WATCHLIST_ENTRY_NOT_FOUND` / `SCHEDULE_NOT_FOUND` | Id does not exist **for you** (Phase 3) |
| 409 | `DUPLICATE_WATCHLIST_ENTRY` | That board is already on your watchlist |
| 409 | `RUN_IN_PROGRESS` | A discovery run (or a scheduler request) is already open; wait for it to finish |
| 422 | `BOARD_NOT_FOUND` | The job board does not exist at Greenhouse / Lever. The message names the board and says where its name comes from |
| 404 | `ANALYSIS_NOT_FOUND` | No analysis with that id / for that job (Phase 4) |
| 502 | `SOURCE_UNAVAILABLE` | The board could not be read right now (network, timeout, server error). Nothing was saved; try again |

## Authentication `/api/v1/auth`

| Method | Path | Body → Response |
|---|---|---|
| POST | `/auth/login` | `{ username, password }` → `{ accessToken, refreshToken, tokenType: "Bearer", expiresIn }` |
| POST | `/auth/refresh` | `{ refreshToken }` → a new pair. The presented refresh token is used up (rotation) |
| POST | `/auth/logout` | `{ refreshToken }` → `204`. Revokes it |
| GET | `/auth/me` | → `{ id, username, role }` (needs a token) |

- **Access token:** JWT, HS256, issuer `job-automation`, 30 minutes, claims `sub` (user id), `roles` (`["ADMIN"]`), `iat`, `exp`, `jti`. No password or personal data inside.
- **Refresh token:** random opaque value, 7 days, single use. Only its SHA-256 is stored in the database.
- Passwords are stored as BCrypt (strength 12). Failed and successful sign-ins are logged (`Login succeeded` / `Login failed`) without the password.

## Profile `/api/v1/profile`

| Method | Path | Purpose |
|---|---|---|
| GET / PUT | `/profile` | Personal information. `PUT` replaces all fields; blank text is stored as `null`, text is trimmed |
| GET | `/profile/{section}` | List items of a section |
| POST | `/profile/{section}` | Create (`201`). A client-supplied `id` is ignored; the server assigns it |
| PUT | `/profile/{section}/{id}` | Replace one item |
| DELETE | `/profile/{section}/{id}` | Delete (`204`) |

`{section}` is one of `education`, `employment`, `projects`, `certifications`, `skills`.

| Section | Fields (required in bold) | Rules |
|---|---|---|
| profile | `fullName, headline, email, phone, city, country, linkedinUrl, githubUrl, portfolioUrl, summary, noticePeriodDays` | `email` well formed; URLs **http(s) only** (a `javascript:` link is refused); notice period 0–365; every text field has a length limit (40 to 5000 characters) |
| education | **`institution`**, **`degree`**, `fieldOfStudy, startDate, endDate, grade, description, sortOrder` | end date not before start date |
| employment | **`company`**, **`title`**, **`startDate`**, `endDate, current, location, employmentType, summary, technologies, sortOrder, bullets[]` | `current=true` ⇒ no `endDate`; `current=false` ⇒ `endDate` required; end not before start; up to 30 bullets of ≤ 1000 characters |
| projects | **`name`**, `role, url, startDate, endDate, summary, technologies, sortOrder, bullets[]` | URL http(s) only; end not before start |
| certifications | **`name`**, `issuer, issueDate, expiryDate, credentialId, credentialUrl, sortOrder` | expiry not before issue; URL http(s) only |
| skills | **`name`**, **`category`**, **`proficiency`**, `yearsExperience` | category: `LANGUAGE FRAMEWORK DATABASE CLOUD DEVOPS AI_ML MESSAGING TESTING TOOL OTHER`; proficiency: `BEGINNER INTERMEDIATE ADVANCED EXPERT`; years 0–60; **name unique per profile, ignoring case** |

**Bullets** (`{ id, text }`) are the atomic verified facts a tailored resume may later select. When an item is updated, a bullet that is sent back with its `id` keeps that id (even when reordered or edited); a bullet without an `id`, or with an id this item does not have, is new (the server always assigns new ids itself); a bullet left out is deleted. This keeps later references to a bullet valid.

## Master resume `/api/v1/master-resume`

| Method | Path | Purpose |
|---|---|---|
| GET | `/master-resume` | The profile assembled live as one structured document: `{ generatedAt, personal, education[], employment[], projects[], certifications[], skills[] }`, every item with its stable `id` |
| POST | `/master-resume/snapshots` | `{ label?, sourceFileName? }` → `201` `{ id, versionNumber, label, contentSha256, sourceFileName, createdAt }`. A snapshot is an **immutable** copy; versions count 1, 2, 3… and cannot be edited or deleted |
| GET | `/master-resume/snapshots` | All snapshots, newest first |
| GET | `/master-resume/snapshots/{id}` | `{ summary, document }`; the SHA-256 is re-checked on read |
| POST | `/master-resume/import` | Body = a master resume document. **Replaces the whole profile** (all or nothing) → `{ education, employment, projects, certifications, skills }` counts |

Import rules: ids in the file are kept (so references survive a round trip) and must be UUIDs and unique; skill names may not repeat; every item is validated like the normal endpoints. If anything is invalid, `400` and **nothing changes** (verified). Use `POST /snapshots` first if you want a way back; the Angular screen does this automatically ("Before import") when the profile is not empty.

## Job preferences `/api/v1/preferences`

| Method | Path | Purpose |
|---|---|---|
| GET | `/preferences` | The full document. On first read it is created with the 20 default roles of the specification (see decision I-08) |
| PUT | `/preferences` | Replaces the full document; unchanged rows keep their ids |

Document: `minSalary, maxSalary, salaryCurrency (3 capital letters, default INR), minExperienceYears, maxExperienceYears, postedWithinDays (1–90), roles[{category, title, enabled}], locations[], workModes[] (REMOTE | HYBRID | ONSITE, any case on input), requiredSkills[], optionalSkills[], companySizes[], companyTypes[], industries[], employmentTypes[], excludedCompanies[], excludedTitles[], excludedKeywords[]`.
Rules: list values are trimmed, blanks dropped, duplicates removed ignoring case; a role **title** must be unique across categories (otherwise `400`); `minSalary ≤ maxSalary`; salary and experience ranges are checked together.

## Planned in later phases (not built)

| Method | Path | Purpose | Phase |
|---|---|---|---|
| CRUD | `/standing-answers` | Pre-approved form answers | 8 |
| GET (internal) | `/internal/profile-for-analysis` | Minimal skills/experience subset for the AI service | 4 |
| — | events `PreferencesUpdated`, `ProfileUpdated` | Not needed yet: job discovery reads the preferences directly (decision D-35) | 4+ |

## Job Discovery (Phase 3, implemented) — `job-discovery-service`, port 8082

### Jobs `/api/v1/jobs`

| Method | Path | Purpose |
|---|---|---|
| GET | `/jobs` | Discovered jobs, newest first by default |
| GET | `/jobs/{id}` | One job with its full description |

`GET /jobs` query: `q` (text in the title, company name or location, any letter case), `status` = `ACTIVE` (default) \| `CLOSED` \| `ALL`, `workMode` = `REMOTE` \| `HYBRID` \| `ONSITE` \| `UNKNOWN`, `companyId`, `newSinceDays`, `page` (0), `size` (20, max 100), `sort` = `field,asc|desc` with field one of `postedAt`, `firstSeenAt` (default, descending), `lastSeenAt`, `companyName`, `title`. A bad value answers `400 VALIDATION_FAILED` and says which values are allowed.

Job summary: `{ id, companyName, title, location, workMode, department, employmentType, applyUrl, postedAt, firstSeenAt, lastSeenAt, status (ACTIVE|CLOSED), matchedRole, matchedSkills[] }`.
Job detail: `{ job: <summary>, description, companyId, closedAt, listings: [{ source, boardToken, externalId, url, lastSeenAt }] }`. **`description` is plain text** (decision D-30). `applyUrl` always points to the posting on the company's own job board; this app never applies for you from this screen.

### Company watchlist `/api/v1/watchlist`

| Method | Path | Body → Response |
|---|---|---|
| GET | `/watchlist` | → entries `{ id, name, sourceType, sourceLabel, boardToken, enabled, notes, lastCheckedAt, lastStatus, lastError, lastJobCount }` |
| POST | `/watchlist` | `{ boardUrl }` **or** `{ sourceType, boardToken }`, plus optional `name`, `enabled`, `notes` → `201` entry. The board is **read once to prove it exists**; the name defaults to the board's name |
| PUT | `/watchlist/{id}` | `{ name, enabled?, notes? }` → entry |
| DELETE | `/watchlist/{id}?deleteJobs=false` | `204`. Jobs already found stay unless `deleteJobs=true` |

`boardUrl` is understood for these hosts: `boards.greenhouse.io/<name>` (also the `…/embed/job_board?for=<name>` form), `job-boards.greenhouse.io/<name>`, `job-boards.eu.greenhouse.io/<name>`, `jobs.lever.co/<name>`, `jobs.eu.lever.co/<name>`; the `https://` may be left out and a link to one posting is accepted (the board name is taken from it). Anything else answers `400 VALIDATION_FAILED` ("not a Greenhouse or Lever job board"); a board token may only contain letters, digits, `.`, `_`, `-`. Unknown board → `422 BOARD_NOT_FOUND`; board unreachable → `502 SOURCE_UNAVAILABLE` (nothing is saved in either case); already present → `409 DUPLICATE_WATCHLIST_ENTRY`.

### Discovery runs `/api/v1/discovery/runs`

| Method | Path | Purpose |
|---|---|---|
| POST | `/discovery/runs` | Start a run now. Answers `202` at once with the run in status `RUNNING`; poll `GET /discovery/runs/{id}`. `409 RUN_IN_PROGRESS` if one is open |
| GET | `/discovery/runs?page=&size=` | History, newest first |
| GET | `/discovery/runs/{id}` | `{ run, sources[] }`: one entry per company with what was fetched, matched, new, updated, closed, **why jobs were rejected** (`rejected`: JSON text, reason → count) and the error message if it failed |

Run: `{ id, trigger (MANUAL|SCHEDULED|CATCHUP), status (RUNNING|SUCCEEDED|PARTIAL|FAILED|SKIPPED), correlationId, scheduleRunId, startedAt, finishedAt, durationMs, companiesTotal, companiesOk, companiesFailed, jobsFetched, jobsMatched, jobsNew, jobsUpdated, jobsClosed, message }`.
`SKIPPED` = nothing was done (no enabled role, an empty watchlist, or another run was already in progress); `message` says which. `PARTIAL` = some companies failed, the others were saved. Rejection reasons: `ROLE, LOCATION, WORK_MODE, EXCLUDED_COMPANY, EXCLUDED_TITLE, EXCLUDED_KEYWORD, TOO_OLD, MISSING_SKILL`.

**How a run decides** (the filters come from `/preferences`, read at the start of each run): the job title matches an enabled role; location and work mode fit; company, title and keywords are not excluded; the job is not older than "posted within"; and, if "skills a job should ask for" is not empty, the text mentions **at least one** of them. **Not applied in Phase 3:** salary, experience years, company size/type, industry, employment type (decision D-27).

### Sources `/api/v1/sources`

`GET /sources` → `[{ id, name, level, description }]`, `level` = `AUTOMATED` (Greenhouse, Lever, Lever EU, Workday) \| `PLANNED` (alert emails) \| `NOT_AUTOMATED` (LinkedIn/Naukri search, review sites). It exists so the screen can say plainly what the app does and does not do.

## AI Analysis (Phase 4, port 8084; through the gateway under `/api/v1/analyses` and `/api/v1/ai`)

All need an ADMIN token.

| Method | Path | Returns |
|---|---|---|
| GET | `/analyses?status=&minScore=&sort=&page=&size=` | Page `{items, page, size, totalItems, totalPages}`. `status` = `PENDING`, `DONE`, `FAILED` or `ALL` (default); `sort` = `score`, `completedAt` or `createdAt`, optionally `,asc`/`,desc`. Each item: `id, jobId, jobTitle, companyName, status, score, recommendation, attempts, errorCode, errorMessage, createdAt, completedAt` |
| GET | `/analyses/{id}` | `{ analysis, applyUrl, modelId, promptVersion, result }` — `result` holds the breakdown: score parts, per-skill evidence (`verified: false` = the claim was not found in your profile and was downgraded), seniority and location fit, red flags and the summary. Plain text and numbers; show as text |
| GET | `/analyses/by-job/{jobId}` | The same for a job (404 `ANALYSIS_NOT_FOUND` if the job has none yet) |
| POST | `/analyses` body `{ "jobId": "…" }` | 202. Queues an analysis for one of your jobs (reuses the row if one exists) |
| POST | `/analyses/{id}/requeue` | 202. Puts a finished or failed analysis back to PENDING (it is paid for again) |
| GET | `/ai/usage` | `{ period, spentUsd, budgetUsd, remainingUsd, calls, inputTokens, outputTokens, exhausted }` for the current UTC month |
| GET | `/ai/status` | `{ apiHost, model, promptVersion, workerEnabled, paused, pausedReason, pausedUntil, pending, done, failed }` — host only, never the key |

`errorCode` of a FAILED analysis: `REFUSED` (model declined), `TRUNCATED` (answer cut off), or the last error class after retries (auth, billing, rate limit, upstream, invalid response).

## Internal endpoints (service to service; not routed by the gateway)

Need a service token (role `SERVICE`). Through the gateway they do not exist (404/403, verified). Called directly, a user token is answered `403`, and a service token on any user endpoint is answered `403` (both verified).

| Service | Method | Path | Returns |
|---|---|---|---|
| user-profile-service | GET | `/api/v1/internal/users/primary` | `{ id, username }` of the one account |
| user-profile-service | GET | `/api/v1/internal/users/{userId}/profile-for-analysis` | `{ headline, summary, country, totalYears, skills[], roles[≤6, each ≤4 highlights] }` — no name, e-mail, phone or links (Phase 4) |
| job-discovery-service | GET | `/api/v1/internal/jobs/{id}` | The job including `userId` and the plain-text description (Phase 4) |
| user-profile-service | GET | `/api/v1/internal/users/{userId}/preferences` | The job-search filters of that user (same document as `/preferences`); no profile text or contact details |

## Dashboard / Logs
| GET | `/tracking/analytics` (metrics) · `/logs/executions?type=` (execution history) · `/logs/search` (Loki proxy, if D-14b) |
|---|---|

Final contracts (request/response schemas) are generated and checked in per phase via OpenAPI.
