# DATABASE DESIGN

**Status:** `user_db` (Phase 2), `job_db` and `scheduler_db` (Phase 3) are implemented — see the "as built" sections below. `skeleton_db` exists since Phase 1. All other databases are still the Phase 0 proposal.

## Principles
- One MySQL instance (8.4 LTS, to be confirmed), ten logical databases, **one MySQL user per service** with privileges on its own DB only.
- Flyway migrations per service under `src/main/resources/db/migration` (`V1__init.sql`, …). Hibernate `ddl-auto=validate`.
- Primary keys: `CHAR(36)` UUID (cross-service IDs are UUIDs; no cross-DB foreign keys). Every table has `created_at`, `updated_at`, `created_by`/`updated_by` where relevant, and `version` for optimistic locking on mutable aggregates.
- Foreign keys only inside a service. References to other services' records are plain UUID columns with an index.
- Money/salary as `DECIMAL(12,2)` plus currency code. Timestamps in UTC.
- Event-handling tables in every service that consumes/produces events: `processed_event(id PK = "<consumer>:<eventId>", processed_at)` (as built and verified in the skeleton service; a single string key instead of a composite key) for idempotency and `outbox_event` for the transactional outbox. **Both are built since Phase 3** in `job_db` and `scheduler_db` (columns under "Messaging tables" below; the outbox row stores the whole envelope as JSON instead of the earlier `aggregate_id`/`payload` idea).

## Ownership and planned core tables

| DB | Owner | Planned tables (high level) |
|---|---|---|
| user_db | user-profile | **Built in Phase 2:** see "user_db as built" below. Planned later: `standing_answer` (pre-approved answers to common form questions) |
| job_db | job-discovery | **Built in Phase 3:** `watchlist_company`, `job`, `job_listing`, `discovery_run`, `discovery_run_source`, `outbox_event`, `processed_event` (see below). The planned `job_source` table was not needed: the source is a column |
| analysis_db | ai-analysis | **Built (Phase 4):** `job_analysis` (one row per job: status, score, recommendation, `result_json` incl. per-skill evidence, attempts, error), `claude_call` (ledger: model, tokens, cost_usd, outcome; no prompt or response text), `outbox_event`, `processed_event`. Skill matches and prompt versions live inside `result_json` / `prompt_version` instead of separate tables |
| company_db | company-intelligence | `company`, `company_report`, `report_datum` (value, source, retrieved_at), `manual_review_input` |
| resume_db | resume | `resume_version`, `cover_letter_version`, `document_file` (path, sha256, size), `ats_estimate`, `generation_run` |
| approval_db | approval | `approval`, `approval_snapshot` (immutable), `approval_history` |
| application_db | application-automation | `application_attempt`, `form_answer`, `manual_intervention`, `submission_evidence`, `automation_run` |
| tracking_db | tracking | `application`, `status_history`, `interview`, `assessment`, `offer`, `follow_up` |
| notification_db | notification | `notification_setting`, `notification`, `email_log` |
| skeleton_db | skeleton-service (Phase 1 only) | `ping_record`, `processed_event`, `flyway_schema_history` |
| scheduler_db | scheduler | **Built in Phase 3:** `schedule`, `schedule_run`, `outbox_event`, `processed_event`. No lock table: the unique key on `(schedule_id, slot_at)` is the lock |

## Key constraints
- `job`: unique on `(user_id, fingerprint)` — fingerprint = SHA-256 of normalised company + title + location, so the same job is stored once (built; verified live and with fake boards).
- `approval`: unique on (`job_id`, `resume_sha256`, `cover_letter_sha256`) for active approvals.
- `application_attempt`: unique on (`job_id`, `portal`) where status in a non-terminal or `SUBMITTED` state — prevents duplicate applications.
- `submission_evidence`: required (confirmation text/screenshot path/reference) before status can be `SUBMITTED` (enforced in service logic + check constraint).

Detailed DDL is produced per service in its own phase.

## user_db as built (Phase 2, Flyway `V1__init.sql`)

Hibernate runs with `ddl-auto=validate`, so the entities are checked against this schema at every start (verified: the service starts and queries work against the migrated schema). Every foreign key lives inside this database; `ON DELETE CASCADE` removes children with their parent.

| Table | Purpose | Notes |
|---|---|---|
| `app_user` | The sign-in account | `username` unique; `password_hash` = BCrypt (strength 12); `role`; `enabled`; `failed_attempts`, `locked_until` (lockout); optimistic `version` |
| `refresh_token` | One row per issued refresh token | Stores **only the SHA-256** (`token_hash`, unique) — never the token; `expires_at`, `revoked_at` |
| `profile` | Personal information, one row per user | `uk_profile_user`; URLs and e-mail as text; `notice_period_days` |
| `education`, `employment`, `project`, `certification` | Profile sections | `profile_id` FK, `sort_order`, dates are `DATE`, `employment.is_current` |
| `employment_bullet`, `project_bullet` | Ordered achievement lines | `position`, `text` ≤ 1000; **ids are stable** across edits so a resume can reference one fact |
| `skill` | Verified skills | unique `(profile_id, name)`; `category`, `proficiency`, `years_experience DECIMAL(4,1)`. The unique key is case-insensitive under MySQL's default collation, and the service checks case-insensitively as well |
| `master_resume_version` | **Immutable** snapshots of the assembled master resume | `version_number` unique per user; `snapshot_json` (LONGTEXT); `content_sha256`; `source_file_name`. The service never updates or deletes these rows |
| `job_preference` | Salary, experience and freshness filters, one row per user | `salary_currency CHAR(3)` default `INR`; `DECIMAL(14,2)` salaries |
| `preference_role` | Job titles to search, grouped by `category`, with `enabled` | unique `(preference_id, title)` — a title exists once across categories |
| `preference_item` | One row per list entry | `item_type` ∈ LOCATION, WORK_MODE, REQUIRED_SKILL, OPTIONAL_SKILL, COMPANY_SIZE, COMPANY_TYPE, INDUSTRY, EMPLOYMENT_TYPE, EXCLUDED_COMPANY, EXCLUDED_TITLE, EXCLUDED_KEYWORD; unique `(preference_id, item_type, item_value)` |

Design choices: IDs are service-generated UUID strings (`CHAR(36)`); timestamps are UTC `DATETIME(6)`; preferences use one table per shape (scalars, roles, items) instead of JSON so later services can filter with plain SQL. The profile **is** the structured master resume: `GET /master-resume` assembles it live, and a snapshot freezes a copy (decision I-10).

Not built yet in `user_db`: `standing_answer` (Phase 8). The `processed_event` / `outbox_event` tables arrive with the first event this service publishes or consumes (not needed yet, decision D-35).

## job_db as built (Phase 3, Flyway `V1__init.sql`)

IDs are service-generated UUID strings, timestamps UTC `DATETIME(6)`, every mutable table has an optimistic-locking `version`. `ddl-auto=validate` checks the entities against this schema at every start. `user_id` columns are plain UUIDs of the account in `user_db` (no cross-database key).

| Table | Purpose | Notes |
|---|---|---|
| `watchlist_company` | Companies whose public job board is read on every run | unique `(user_id, source_type, board_token)`; `enabled`; result of the last check: `last_checked_at`, `last_status`, `last_error` (cut to 500 characters), `last_job_count` |
| `job` | One row per distinct job | unique `(user_id, fingerprint)`; `company_id` → `watchlist_company` with `ON DELETE SET NULL` (jobs survive removing a company); `work_mode` REMOTE/HYBRID/ONSITE/UNKNOWN; `description_text` (MEDIUMTEXT, **plain text**); `apply_url`; `posted_at`; `first_seen_at`, `last_seen_at`; `status` ACTIVE/CLOSED + `closed_at`; `first_run_id`; `matched_role`, `matched_skills` (comma separated) |
| `job_listing` | Where a job was seen: one row per board posting id | unique `(source_type, board_token, external_id)`; `job_id` with `ON DELETE CASCADE`; `source_updated_at` is the board's own "updated" time, used to decide whether a description must be read again |
| `discovery_run` | Execution history: one row per run | `trigger_type`, `status`, `correlation_id`, `schedule_run_id` (the scheduler's id, if it asked), counters (`companies_*`, `jobs_fetched/matched/new/updated/closed`), `duration_ms`, `message` |
| `discovery_run_source` | One row per company in that run | what was fetched/matched/new/updated/closed, `rejected_json` (reason → count) and `error_message`; `ON DELETE CASCADE` from the run |

Design notes: fingerprints and listings are separate so a job re-posted under a new board id updates the old row instead of duplicating it; closing a job keeps it (history) rather than deleting; a run's per-company rows are the answer to "why was this job not shown".

## scheduler_db as built (Phase 3, Flyway `V1__init.sql`)

| Table | Purpose | Notes |
|---|---|---|
| `schedule` | When discovery runs | unique `(user_id, name)`; `run_times` = local times `"09:00,18:00"`; `timezone` IANA name; `enabled`; `catch_up_hours` (default 12) |
| `schedule_run` | One row per planned slot or manual run — the history | unique `(schedule_id, slot_at)` makes **a slot run at most once even if two checks race**; manual runs have `slot_at NULL` (MySQL allows several NULLs); `trigger_type` SCHEDULED/CATCHUP/MANUAL; `status` REQUESTED/SUCCEEDED/PARTIAL/FAILED/SKIPPED/TIMED_OUT; result counters filled in from the discovery service's answer; `correlation_id`, `discovery_run_id` |

## Messaging tables (job_db and scheduler_db; the same two tables in each)

| Table | Columns | Purpose |
|---|---|---|
| `outbox_event` | `id`, `event_type`, `routing_key`, `correlation_id`, `envelope_json`, `status`, `attempts`, `created_at`, `sent_at`, `last_error` | The event is written in the same transaction as the state change. A relay sends pending rows every 2 seconds, marks a row sent only after the broker confirmed it, tries up to 10 times and cleans up old sent rows hourly. Index `(status, created_at)` |
| `processed_event` | `id` = `<consumer>:<eventId>`, `processed_at` | A consumer inserts the key in the same transaction as its side effect; a repeated event finds the key and is ignored |

Not built yet: `user_db` still has no messaging tables (it publishes no events, decision D-35).
