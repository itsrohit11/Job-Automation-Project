# ARCHITECTURE — AI Job Search & Application Automation Platform

**Phase:** 0 approved 2026-11-01; Phases 1 (infrastructure), 2 (User & Profile, sign-in, first screens) 3 (Job Discovery, Scheduler, six screens) and 4 (AI Analysis, Recommendations screen; verified against a fake Anthropic API only) built and verified in the AI workspace, Windows run pending — see `DEVELOPMENT_STATUS.md`
**Date:** 2026-11-01 (updated 2026-11-14)
**Status:** Architecture approved (decisions in `DECISION_LOG.md`). Implemented and verified so far: Phase 1 (Eureka, gateway, shared libraries, a walking-skeleton service, MySQL, RabbitMQ, logging, Angular shell), Phase 2 (`user-profile-service`, JWT sign-in at the gateway and the service, Angular login, Profile, Skills and Job Preferences screens) and Phase 3 (`job-discovery-service`, `scheduler-service`, the transactional outbox, service tokens, and the Job Discovery, Job Details, Company Watchlist, Scheduler, Integration Settings and System Logs screens) and Phase 4 (`ai-analysis-service` with the Claude client, ledger and budget cap, and the Recommendations screen; the real Anthropic API has not been called yet). The other business services below are still design.

Companion documents: `DECISION_LOG.md` (open + approved decisions), `DATABASE_DESIGN.md`, `API_DOCUMENTATION.md`, `EVENT_CONTRACTS.md`, `LOGGING_AND_MONITORING.md`, `DEVELOPMENT_STATUS.md`.

---

## 1. Understanding of the requirements

A **single-user, human-in-the-loop** pipeline that runs on your Windows laptop:

1. Twice a day, find jobs matching your filters from permitted sources.
2. De-duplicate, normalise, and have Claude summarise, score and gap-analyse each job.
3. Research the company (ratings, sentiment, red flags) with source + date.
4. For jobs above a threshold, generate a tailored ATS-friendly resume + cover letter (PDF) **using only verified facts from your master resume**.
5. Put every job in front of you for an **individual** Approve / Reject / Request-changes decision.
6. After approval, drive the employer's application form (Workday first) with Playwright, stop on anything unknown/sensitive, show you the completed form, and submit **only after your final confirmation**.
7. Track status, notify by email + dashboard.

### Non-negotiable invariants (enforced in code, not just policy)

| # | Invariant | Where enforced |
|---|---|---|
| I1 | No submission without an approval bound to the exact job + resume version + cover-letter version | Approval Service (content hashes) + Application Service re-verifies before every submit |
| I2 | If an approved document changes, approval is invalidated | Approval Service listens for document-version events |
| I3 | Never claim success without portal confirmation | Application Service: `SUBMITTED` only set with captured confirmation evidence |
| I4 | Never fabricate resume content | Structured master resume + programmatic validator (§6.2) |
| I5 | Never bypass CAPTCHA / MFA / anti-bot | Automation stops → `NEEDS_MANUAL_INTERVENTION` |
| I6 | No duplicate applications | Unique constraint on (job fingerprint, portal) + idempotency keys; submit step never auto-retried |
| I7 | External text (JDs, reviews, web pages) is untrusted | Prompt-injection controls (§6.3) |
| I8 | Never log secrets / unnecessary PII | Central masking in `common-logging` |

---

## 2. Reality check on integrations (read this early)

Your spec correctly says not to assume LinkedIn Premium gives API access. Here is the honest picture. **I have not verified these against current terms in this session; I will re-verify each source before building its adapter (Phase 3/5).**

| Source | Public/official API for job search? | Proposed approach | Manual step? |
|---|---|---|---|
| **LinkedIn** | No public job-search API for individuals. Premium does not change this. Automated scraping/applying is against its terms and a common cause of account restrictions. | **Ingest LinkedIn job-alert emails** (IMAP/Gmail API, read-only) + deep-link out to the official URL for manual apply. | Yes |
| **Naukri** | No public API to my knowledge; ToS restricts automation. | Same: job-alert email ingestion + deep links. | Yes |
| **Company career sites (Greenhouse / Lever / Ashby boards)** | Yes — public, documented JSON job-board endpoints. | Primary Phase 3 source for a **company watchlist**. | No |
| **Workday career sites** | Each tenant exposes a JSON endpoint behind its public career page (widely used, not a documented public API). | Adapter per tenant; treated as "accessible listing". Must be re-validated per tenant. | Maybe |
| **Aggregator APIs (e.g. Adzuna, Jooble)** | Yes (free tiers, India coverage varies). | Optional extra sources. | No |
| **Glassdoor / Indeed / AmbitionBox (reviews)** | No open API for reviews to my knowledge; scraping is ToS-restricted and bot-protected. | See Decision D-04: link-out + user-pasted text summarised by Claude, or a licensed data provider. | Yes |

**Consequence for expectations:** "searches LinkedIn and Naukri automatically every day" is *not* achievable in a compliant way. What *is* achievable: your alert emails from those sites + public ATS boards + watchlisted companies, which in practice covers a lot.

**Applying:** Workday requires a candidate account **per employer tenant**, often with email verification, and sometimes CAPTCHA. First-time account creation per company will be a manual intervention. Form structure varies by tenant, so the Workday adapter will be brittle and need maintenance. "ATS score" is also not a real number any ATS gives you; we compute an *estimated* keyword/format match and label it as such (never guaranteed).

---

## 3. Proposed technology versions (to be pinned in Phase 1)

Verified in this session (web search, Nov 2026):

| Item | Proposal | Evidence |
|---|---|---|
| Spring Cloud | **2025.1.2 (Oakwood)** or later | Compatible with Spring Boot 4.0.7 and adds support for 4.1.0; includes a Spring Cloud Gateway CVE fix (CVE-2026-47825). |
| Spring Boot | **4.1.x** (or 4.0.x) | Boot 4.1.0 requires Cloud 2025.1.2; the 2025.0.x/Boot 3.5 line reached end of OSS support in June 2026, so I do not recommend starting on it. |
| Angular | **22.x** | v22 released 3 Jun 2026 and is the current stable line; v21 is in security-only support. |

**Pinned and tested together in Phase 1:** Java 21.0.12, Spring Boot 4.1.2, Spring Cloud 2025.1.4 (Gateway 5.0.4, Eureka 5.0.3), Hibernate 7.4.13, Flyway 12.4.0, MySQL 8.4.13, RabbitMQ 4.4.0, Jackson 3.1.7, Angular 22.2.x, Maven 3.9.11.

Still to pin when first used: springdoc-openapi, Resilience4j, Playwright for Java, OpenHTMLtoPDF/PDFBox. (Previously listed as unverified: Java **21 LTS** (Boot 4 supports 17–25+; 25 is also an option), MySQL **8.4 LTS**, RabbitMQ **4.x**, Flyway, springdoc-openapi (Boot-4-compatible line), Resilience4j, Playwright for Java, Micrometer Tracing/OpenTelemetry, OpenHTMLtoPDF/PDFBox, Node LTS, Maven.)

Note: Boot 4 is a young major release (modularised starters, Jackson 3). Expect some library-compatibility friction; Phase 1 includes a "walking skeleton" specifically to flush that out before we build on it.

---

## 4. High-level architecture

```mermaid
flowchart LR
  subgraph Browser
    UI[Angular 22 SPA :4200]
  end
  subgraph Host["Your Windows laptop"]
    GW[API Gateway :8080<br/>JWT validation, routing,<br/>correlation ID, rate limit]
    EU[(Eureka :8761)]
    subgraph Services
      USR[User & Profile :8081]
      JOB[Job Discovery :8082]
      AI[AI Analysis :8084]
      CMP[Company Intelligence :8083]
      RES[Resume & Cover Letter :8085]
      APR[Approval :8086]
      APP[Application Automation :8087<br/>runs natively - headed browser]
      TRK[Tracking :8088]
      NOT[Notification :8089]
      SCH[Scheduler :8090]
    end
    MQ{{RabbitMQ :5672}}
    DB[(MySQL :3306<br/>10 logical DBs)]
    FS[/Local document store<br/>PDFs/]
  end
  CLAUDE[(Anthropic Claude API)]
  SRC[(Job sources:<br/>ATS boards, alert emails, aggregators)]
  PORTAL[(Employer portals<br/>Workday etc.)]
  SMTP[(SMTP)]

  UI --> GW --> Services
  Services -. register .-> EU
  Services <--> MQ
  Services --> DB
  AI --> CLAUDE
  RES --> CLAUDE
  CMP --> CLAUDE
  APP --> CLAUDE
  JOB --> SRC
  APP --> PORTAL
  NOT --> SMTP
  RES --> FS
  APP --> FS
```

**Deployment note:** infrastructure (MySQL, RabbitMQ, optional observability) runs in Docker Compose. Java services run in Compose too *except* the **Application Automation Service, which I recommend running natively on Windows** so Playwright opens a visible (headed) browser you can watch, log into, and use to solve CAPTCHA/MFA (see D-05).

---

## 5. Services

| Service | Port | DB | Owns | Calls (sync) | Publishes | Consumes |
|---|---|---|---|---|---|---|
| discovery-server | 8761 | — | Registry | — | — | — |
| api-gateway | 8080 | — | Routing, **verifies the JWT** (built, Phase 2) | all (proxy) | — | — |
| user-profile-service | 8081 | user_db | **Built (Phase 2):** sign-in, profile, master resume (structured + immutable snapshots), preferences; issues JWT. Phase 3 added two internal endpoints for other services | — | `ProfileUpdated`, `PreferencesUpdated` (designed; not published — decision D-35) | — |
| job-discovery-service | 8082 | job_db | **Built (Phase 3):** watchlist, jobs (deduplicated, plain text), run history; Greenhouse / Lever adapters | user (preferences, with a service token) | `JobDiscovered`, `JobDiscoveryRunFinished` | `JobDiscoveryRequested` |
| ai-analysis-service | **8084** (swapped with company-intelligence in Phase 4) | analysis_db | **Built (Phase 4):** job analysis (skill evidence, seniority/location fit, red flags, summary), score computed in code, ledger `claude_call` with $10/month hard cap, key guard, worker with retry/pause | job (internal `GET /internal/jobs/{id}`), user (internal minimal profile subset), Anthropic Messages API (outbound) | `JobAnalysisCompleted` | `JobDiscovered` |
| company-intelligence-service | 8083 | company_db | Company reports with source+date | — | `CompanyResearchCompleted` | `JobDiscovered` |
| resume-service | 8085 | resume_db (+ PDF files) | Resume/CL versions, PDFs, ATS estimate | user (master resume), analysis | `ResumeGenerationCompleted`, `CoverLetterGenerationCompleted` | `JobAnalysisCompleted` (score ≥ threshold), `ApprovalChangesRequested` |
| approval-service | 8086 | approval_db | Approval records + **immutable snapshots** | resume (hashes) | `ApprovalRequested`, `ApplicationApproved`, `ApplicationRejected`, `ApprovalChangesRequested`, `ApprovalInvalidated` | `JobAnalysisCompleted`, `CompanyResearchCompleted`, `Resume/CoverLetterGenerationCompleted` |
| application-automation-service | 8087 | application_db | Application attempts, form answers, evidence | approval (verify), resume (PDF), user (profile) | `ApplicationSubmissionRequested`, `ApplicationSubmitted`, `ApplicationSubmissionFailed` | `ApplicationApproved` |
| application-tracking-service | 8088 | tracking_db | Status history, interviews, offers, analytics | — | — | all lifecycle events |
| notification-service | 8089 | notification_db | Email settings/log, in-app notifications | — | — | lifecycle events |
| scheduler-service | 8090 | scheduler_db | **Built (Phase 3):** schedules, slots, catch-up, run history | user (finds the account, with a service token) | `JobDiscoveryRequested` | `JobDiscoveryRunFinished` |

### Why Approval stores a snapshot
The Approval Center needs data from five services. Instead of fanning out at view time (and risking that what you *see* differs from what was *approved*), Approval stores an **immutable snapshot** at `ApprovalRequested` (job summary, score, company summary, salary, URL, and SHA-256 hashes of the resume and cover-letter PDFs). It is also the audit record of exactly what you agreed to.

### Boundary note (honest cost/benefit)
Ten business services + gateway + registry is heavy for a one-user tool (roughly a dozen JVMs; budget several GB of RAM). You confirmed microservices, so I follow the spec; mitigations: per-phase "start only what you need" profiles, capped heap sizes, and (D-13) check your laptop's RAM. Consolidation (e.g. Notification + Tracking) remains possible later without changing the contracts.

---

## 6. Key design decisions

### 6.1 Approval integrity
`approval = (jobId, resumeVersionId, resumeSha256, coverLetterVersionId, coverLetterSha256, snapshotId)`. Application Service re-fetches hashes from Resume Service and compares before filling *and* before submitting. Mismatch → `ApprovalInvalidated`, status back to `AWAITING_APPROVAL`.

### 6.2 Resume truthfulness (I4)
- Master resume is **structured data** (roles, dates, bullets, projects, skills, each with a stable ID), not free text.
- Claude may only **select, reorder and rephrase** existing items; the output is JSON referencing item IDs.
- A deterministic **validator** rejects the result if it adds a skill/technology/employer/date/number not present in the master, or alters dates. Failed validation → regenerate once → else flag for you.
- "ATS score" = estimated keyword coverage + format checks (single column, standard headings, real text layer), shown with that label.

### 6.3 Prompt-injection controls (I7)
JDs/reviews are passed as clearly delimited *data*; the model gets no tools and cannot trigger actions; outputs must match a JSON schema; side effects only happen in our code after validation; suspicious instructions in source text are flagged in logs.

**As built (Phase 4, D-41/D-43/D-44):** the posting sits inside `<job_posting>` declared untrusted in the system prompt; look-alike tags, control characters and anything past 12,000 characters are removed; no tools are offered; the JSON answer is validated (enums, sizes, `<`/`>` stripped); a skill claim not found as a whole word in the profile is downgraded to NONE; only job text and a minimal profile subset (no name, e-mail, phone, links or employers) are sent. Tested with an injection posting (score 51, SKIP, 2 claims downgraded).

### 6.4 Cost control
Stage gating: cheap analysis for every job → resume/cover letter only above a score threshold and daily cap. Configurable model per task, token ledger per call, monthly budget with hard stop (D-07).

**As built (Phase 4, D-38/D-39):** default model `claude-haiku-5-5`; every call is a row in `claude_call`; before a call the worst case (estimated input + max output tokens) is checked against the UTC-month spend and the $10 cap, and the call is skipped (job stays PENDING) if it would exceed it. Prices are configurable estimates; the Anthropic console is the authority. The "resume only above a score threshold" gate belongs to Phase 6.

### 6.5 Scheduler on a laptop (as built in Phase 3, decision D-31)
A sleeping laptop silently misses `@Scheduled` runs, so the scheduler does not rely on timers firing at the right second. Every 30 seconds it computes, from the schedule (local times in an IANA zone, default 09:00 and 18:00 `Asia/Kolkata`), which slots are due and not yet recorded:
- Each slot is a row with a **unique key `(schedule_id, slot_at)`**, so it runs at most once even if two checks race.
- If several slots were missed, **only the latest** runs, labelled `CATCHUP`, provided it is at most `catchUpHours` old (default 12). A slot at most 5 minutes late is `SCHEDULED`. Slots from before the schedule was last saved never run retroactively.
- A slot that comes due while a request is still open is recorded as `SKIPPED` (no overlap). A request without an answer after 45 minutes is closed as `TIMED_OUT`.
- The scheduler only **asks** (`JobDiscoveryRequested` through the outbox); job discovery does the work and answers with `JobDiscoveryRunFinished`, so the scheduler has no synchronous dependency on it.
Verified live, including a 6-minute outage of the scheduler across a slot (see `DEVELOPMENT_STATUS.md`).

### 6.5a Job discovery pipeline (as built in Phase 3, decisions D-26 to D-30)

```mermaid
flowchart LR
  T[Run requested<br/>scheduler event or button] --> P[Read preferences<br/>from user-profile]
  P --> W[For each enabled company<br/>on the watchlist]
  W --> L[Read the board's job list<br/>Greenhouse / Lever]
  L --> S1[Stage 1 on list data:<br/>role, location, work mode,<br/>exclusions, age]
  S1 --> D[Read descriptions only for<br/>new or changed candidates]
  D --> S2[Stage 2 on the text:<br/>excluded keywords, age,<br/>at least one required skill]
  S2 --> N[Plain text + fingerprint<br/>SHA-256 company/title/location]
  N --> DB[(One transaction per company:<br/>save jobs, close vanished ones,<br/>outbox: JobDiscovered)]
  DB --> F[Run finished:<br/>history + JobDiscoveryRunFinished]
```
Every job that is dropped is counted under one reason, so the screen can show *why* a board of 145 jobs produced 14. A failed or empty board never closes stored jobs, and a company that fails half-way saves nothing of that company.

### 6.6 Submission safety
State machine below. `SUBMITTING` is **never auto-retried**; any failure → `FAILED_NEEDS_REVIEW` with screenshots, so a flaky retry can't create a duplicate application.

```mermaid
stateDiagram-v2
  [*] --> DISCOVERED
  DISCOVERED --> ANALYZED
  ANALYZED --> SKIPPED_LOW_SCORE: score < threshold
  ANALYZED --> DOCS_GENERATING
  DOCS_GENERATING --> AWAITING_APPROVAL
  AWAITING_APPROVAL --> APPROVED
  AWAITING_APPROVAL --> REJECTED
  AWAITING_APPROVAL --> CHANGES_REQUESTED
  CHANGES_REQUESTED --> DOCS_GENERATING
  APPROVED --> PREPARING_FORM
  APPROVED --> AWAITING_APPROVAL: document changed (approval invalidated)
  PREPARING_FORM --> NEEDS_MANUAL_INPUT: unknown/sensitive field, CAPTCHA, MFA
  NEEDS_MANUAL_INPUT --> PREPARING_FORM: you resolve
  PREPARING_FORM --> AWAITING_FINAL_CONFIRMATION
  AWAITING_FINAL_CONFIRMATION --> SUBMITTING: you confirm
  SUBMITTING --> SUBMITTED: portal confirmation captured
  SUBMITTING --> FAILED_NEEDS_REVIEW
  SUBMITTED --> [*]
  REJECTED --> [*]
  SKIPPED_LOW_SCORE --> [*]
```

---

### 6.7 Authentication and authorization (as built in Phase 2)

```
Angular ──(1) POST /api/v1/auth/login──▶ gateway (public path) ──▶ user-profile-service
        ◀── access token (JWT, 30 min) + refresh token (opaque, 7 days)
Angular ──(2) any /api/v1/... + Authorization: Bearer <access token> ──▶ gateway
              gateway verifies signature, issuer, expiry ──▶ routes to the service
              the service verifies the same token again (defence in depth)
Angular ──(3) on 401: POST /auth/refresh once (rotates the refresh token), repeat the request; if that fails → login page
```

- **Single user, one `ADMIN` role** (D-10). The account is created once from `.env` on the first start; there is no sign-up.
- **Tokens:** HS256 JWT with a shared `JWT_SECRET` (D-22). Gateway and every service refuse to start with a missing, short (< 32) or placeholder secret. Claims: `sub`, `roles`, `iss=job-automation`, `iat`, `exp`, `jti`.
- **Refresh tokens** are random, single use and stored only as SHA-256. Presenting a used one revokes all of the user's tokens (theft detection). Sign-out revokes it.
- **Passwords:** BCrypt strength 12; a dummy hash is compared for unknown users so response time does not reveal whether a username exists; 5 failures lock the account for 15 minutes.
- **Public paths** (`app.security.public-paths`): only login, refresh, logout and `/actuator/health`. Everything else is `authenticated`; unauthenticated and forbidden answers use the standard JSON error body with a correlation id.
- **Services are not reachable except through the gateway in normal use:** they listen on 127.0.0.1, and each verifies tokens itself, so a direct call to port 8081 without a token is refused (verified).
- **Row ownership:** profile queries are scoped to the signed-in user (the token's `sub`) in code, so another user's id would answer 404. With a single user this cannot be shown end to end yet; it is not separately tested across two accounts.
- **Browser side:** access token in memory, refresh token in `sessionStorage` (D-23); route guard protects everything except `/login`; `returnUrl` accepts in-app paths only (no open redirect).
- **Known limit:** because the secret is shared, a compromised service could mint tokens. Upgrade path: RS256 with the private key only in user-profile-service.

## 7. Service dependency diagram (synchronous REST — everything else is events)

```mermaid
flowchart TD
  SCH[Scheduler] -->|find the user| USR[User & Profile]
  JOB[Job Discovery] -->|read preferences| USR
  AI[AI Analysis] -->|read JD| JOB
  AI -->|skills subset| USR
  RES[Resume] -->|master resume| USR
  RES -->|requirements| AI
  APR[Approval] -->|doc hashes| RES
  APP[Application Automation] -->|verify approval| APR
  APP -->|fetch PDFs| RES
  APP -->|profile fields| USR
```
No cycles. Calls are read-only lookups with timeouts, retries and circuit breakers; all state changes propagate by events. Since Phase 3 the scheduler and job discovery are connected **only by events** (the Phase 0 "manual trigger" arrow became `JobDiscoveryRequested`, decision D-32); the calls into user-profile use short-lived service tokens on endpoints the gateway does not route (D-34).

---

## 8. Database ownership

```mermaid
flowchart LR
  USR[user-profile] --- user_db[(user_db)]
  JOB[job-discovery] --- job_db[(job_db)]
  AI[ai-analysis] --- analysis_db[(analysis_db)]
  CMP[company-intel] --- company_db[(company_db)]
  RES[resume] --- resume_db[(resume_db)]
  APR[approval] --- approval_db[(approval_db)]
  APP[application] --- application_db[(application_db)]
  TRK[tracking] --- tracking_db[(tracking_db)]
  NOT[notification] --- notification_db[(notification_db)]
  SCH[scheduler] --- scheduler_db[(scheduler_db)]
```
One MySQL instance, ten logical databases, one **separate MySQL user per service** granted only its own DB (so "never query another service's DB" is enforced by permissions, not discipline). Cross-service references are plain UUID columns. Detail in `DATABASE_DESIGN.md`.

---

## 9. RabbitMQ event flow

```mermaid
sequenceDiagram
  autonumber
  participant S as Scheduler
  participant J as Job Discovery
  participant A as AI Analysis
  participant C as Company Intel
  participant R as Resume
  participant P as Approval
  participant N as Notification
  participant X as Application
  participant T as Tracking
  S->>J: JobDiscoveryRequested
  J->>S: JobDiscoveryRunFinished
  J->>A: JobDiscovered (per new job)
  J->>C: JobDiscovered
  A->>R: JobAnalysisCompleted (score ≥ threshold)
  A->>P: JobAnalysisCompleted
  C->>P: CompanyResearchCompleted
  R->>P: ResumeGenerationCompleted + CoverLetterGenerationCompleted
  P->>N: ApprovalRequested
  P->>T: ApprovalRequested
  Note over P: You decide in Angular
  P->>X: ApplicationApproved
  P->>T: ApplicationApproved / Rejected
  X->>X: ApplicationSubmissionRequested (after your final confirm)
  X->>T: ApplicationSubmitted / SubmissionFailed
  X->>N: ApplicationSubmitted / SubmissionFailed
```
Events marked as built in `EVENT_CONTRACTS.md` (the first three lines of the diagram) run today; the others are design. Approval opens a record when analysis arrives and completes it as the other parts arrive (it never blocks on a missing company report; it shows "unavailable"). Contracts, retry/DLQ policy and outbox: `EVENT_CONTRACTS.md`.

---

## 10. Backend folder structure (Maven multi-module monorepo)

```
job-automation/
├─ pom.xml                         # parent: BOM, plugin + version management
├─ docker-compose.yml  .env.example
├─ README.md  docs/*.md
├─ infra/
│  ├─ mysql/init/01-create-databases-and-users.sh
│  ├─ rabbitmq/definitions.json    # exchanges, queues, DLQs
│  └─ observability/               # loki, alloy, grafana (compose profile)
├─ libs/                           # cross-cutting ONLY, no domain code
│  ├─ common-events/               # envelope + versioned event records
│  ├─ common-web/                  # error model, correlation filter, Feign/RestClient interceptors
│  ├─ common-security/             # (Phase 2) JWT decoder, stateless filter chain, JSON 401/403; (Phase 3) service tokens
│  ├─ common-messaging/            # (Phase 3) transactional outbox + relay, idempotent consumer
│  └─ common-logging/              # logback-spring.xml, JSON encoder, secret masking
├─ services/
│  ├─ discovery-server/
│  ├─ api-gateway/
│  ├─ user-profile-service/
│  ├─ job-discovery-service/       # (Phase 3) api, application, domain, matching, sources, messaging, config
│  ├─ ai-analysis-service/
│  ├─ company-intelligence-service/
│  ├─ resume-service/
│  ├─ approval-service/
│  ├─ application-automation-service/
│  ├─ application-tracking-service/
│  ├─ notification-service/
│  ├─ scheduler-service/           # (Phase 3) api, application, domain, messaging, config
│  └─ skeleton-service/            # Phase 1 walking skeleton (temporary; removed later)
├─ frontend/                       # Angular 22 app (project name: job-automation-ui)
└─ scripts/                        # start-infra.ps1, start-services.ps1/.sh, generate-secrets.mjs,
                                   # verify-phase1/2/3/4.mjs, verify-phase3-scenarios.mjs, verify-ui-phase2/3.cjs, lib/
```
Per service (package base `com.jobautomation.<service>`):
```
api/            controllers, DTOs, exception handler
application/    use-case services, orchestration
domain/         entities, value objects, domain rules
infrastructure/ persistence (JPA repos), messaging (publishers/consumers/outbox), clients, claude/, playwright/
config/         security, rabbit, feign, scheduling
src/main/resources/db/migration/   V1__init.sql (Flyway)
```

## 11. Angular folder structure

```
src/app/
├─ core/        auth (service, interceptor, guards) ✔, http interceptors (correlation-id, error) ✔,
│               api/ (typed API services) ✔, global error handler, notification/toast service ✔, models ✔
├─ shared/      (built in Phase 2) field-config-driven record form + dialog, CRUD table, confirm dialog,
│               chip-list field; Phase 3 added status-chip; planned: filter-bar, pdf-viewer, score-badge, empty-state
├─ layout/      shell (top navigation with section menus and tabs, sign-out), toasts
└─ features/    (standalone components, lazy-loaded routes, signal-based state, one API service each)
   dashboard/ job-discovery/ ✔ recommendations/ job-details/ ✔ company-intelligence/
   resume-library/ cover-letter-library/ approval-center/ application-tracker/
   profile/ ✔ preferences/ ✔ skills/ ✔ login/ ✔ watchlist/ ✔ notification-settings/
   integration-settings/ ✔ scheduler/ ✔ (scheduler configuration) system-logs/ ✔
```

---

## 12. External integration strategy (summary)

- **Sources:** pluggable `JobSourceAdapter` interface (list a board's jobs, read one job's description → `RawJob`), one adapter per source; each reports `AUTOMATED | MANUAL_ASSIST | UNAVAILABLE` so the UI is honest about what ran. **Built in Phase 3:** the `JobSourceAdapter` interface with Greenhouse, Lever and Lever EU adapters (public read-only JSON, a polite request pace, size and time limits); the `GET /sources` answer and the Integration Settings screen state which sources are automated, planned or not automated. Workday tenants were added afterwards (`WorkdayAdapter`, board name `tenant:pod:site`). Next: alert-email ingestion.
- **Claude:** one internal `ClaudeClient` wrapper (model per task, timeout, retry with backoff, JSON-schema output, token ledger, prompt-version tag). Only job text + minimal skill/experience facts are sent — never phone, email, address, or government IDs.
- **Portals:** `PortalAdapter` interface (`WorkdayAdapter`, `GenericFormAdapter`, `MockPortalAdapter`). Built and tested against a **local mock portal first** (Phase 8) before touching any real employer site.
- **Email:** SMTP via Spring Mail; alert-email *ingestion* uses read-only mailbox access (decided in Phase 3).

## 13. Logging & monitoring (summary — full detail in `LOGGING_AND_MONITORING.md`)

Logback JSON logs per service with daily rotation + size/retention caps; `traceId`/`correlationId` via Micrometer Tracing in MDC, propagated through gateway → services → RabbitMQ headers → Claude/portal calls; secret masking in one shared library; per-domain execution-history tables (job discovery, AI analysis, resume generation, application automation); optional Loki + Grafana (Compose profile, off by default).

---

## 14. Technical risks and limitations

| # | Risk | Impact | Mitigation |
|---|---|---|---|
| R1 | LinkedIn/Naukri/Glassdoor/Indeed/AmbitionBox have no compliant open API; scraping violates ToS and risks account bans | Core "daily search" expectation not met as imagined | Email-alert ingestion, public ATS boards, aggregators, manual-assist links (§2) |
| R2 | Workday varies per tenant; per-tenant accounts; CAPTCHA/MFA | Automation brittle; frequent manual steps | Assisted mode, headed browser on host, persistent profile, manual intervention state, adapters per tenant |
| R3 | LLM hallucination in resumes | Misrepresentation | Structured master + validator (§6.2) + your approval |
| R4 | Prompt injection via JD/review text | Wrong actions/leaks | §6.3 |
| R5 | Claude cost creep | Surprise bill | Stage gating, caps, ledger, budget stop |
| R6 | ~12 JVMs + MySQL + RabbitMQ (+ Loki) on a laptop | Slow/unstable machine | **Measured:** JVM 213–346 MB each, MySQL 190–271 MB (tuned), RabbitMQ 150–215 MB; the Phase 3 backend (6 services) is about 2.2 GB (1.9 GB without the skeleton); ai-analysis adds about 320 MB (Phase 4). Your laptop has 8 GB: heap caps, MySQL tuning, WSL 2 cap, run only the needed services (D-21, closed: keep all services, merge decision at Phase 6) |
| R7 | Laptop sleeps → missed schedules | Missed jobs | Catch-up of the latest missed slot (§6.5), **built and verified in Phase 3** |
| R8 | Boot 4 / Spring Cloud 2025.1 ecosystem is new | Library incompatibilities | Phase 1 walking skeleton; verify each dependency |
| R9 | Distributed-systems complexity (idempotency, ordering, partial failure) | Bugs | Outbox, idempotent consumers, DLQs, correlation IDs, saga-style state machine |
| R10 | "Highest ATS score" can't be measured against real ATS | Overpromise | Labelled estimate only; never guarantee |
| R11 | Eureka is redundant under Docker Compose DNS | Extra moving part | Kept because you confirmed it; low cost |
| R12 | Sensitive form questions (work authorisation, visa, disability, salary) | Wrong/unsafe answers | Never auto-answered; always `NEEDS_MANUAL_INPUT` unless you've pre-approved a stored answer |

---

## 15. Phased roadmap

| Phase | Scope | Exit criteria (actually executed & recorded in DEVELOPMENT_STATUS.md) |
|---|---|---|
| 0 | This document set | You approve architecture + decisions |
| 1 | Infra: MySQL (10 DBs + users), RabbitMQ (topology + DLQs), Eureka, Gateway, Compose, Angular shell, logging foundation, **walking-skeleton service** | **Done in the AI workspace (15/15 end-to-end checks at the time, 16/16 after Phase 2 added the sign-in check)**; Windows run pending. Containers healthy; skeleton registers and routes via gateway; JSON logs; correlation + trace id end-to-end; event round trip + DLQ test |
| 2 | User & Profile (+JWT login) + Angular profile/preferences/skills screens | **Done in the AI workspace:** 24/24 end-to-end checks, 67 Java + 51 Angular unit tests, 15/15 browser checks; Windows run pending. Real resume import is the remaining step on your side |
| 3 | Job Discovery: adapter interface, **one** source, filters, normalisation, dedupe, Scheduler integration (catch-up) | **Done in the AI workspace:** real runs against Greenhouse and Lever boards (15/15), dedupe shown live and in scenarios (12/12), run history recorded in both services, catch-up shown live; 125 Java + 63 Angular unit tests, 16/16 browser checks; Windows run pending. Also built: outbox/idempotent consumers, service tokens, six screens |
| 4 | AI Analysis: Claude wrapper, summaries, score, gaps, ledger | **Done in the AI workspace against a FAKE Anthropic API:** schema-valid outputs, ledger and cap, injection test, retry/pause behaviour — 38 unit tests + 15/15 end-to-end; **the real API has not been called**; Windows run and your key pending |
| 5 | Company Intelligence per decision D-04 | Source+date on every datum; "unavailable" handled |
| 6 | Resume & Cover Letter: structured master, tailoring, validator, PDF, versions | Validator rejects fabricated skill (test); PDF text-extractable |
| 7 | Approval: snapshots, hashes, invalidation, history | Tamper test invalidates approval |
| 8 | Application Automation on **mock portal**, then Workday adapter | Mock end-to-end incl. NEEDS_INPUT + final confirm; no-duplicate test |
| 9 | Tracking + Notification | Events → status history + emails delivered |
| 10 | Dashboard integration/polish (screens built incrementally from Phase 2 — see D-12) | All 17 screens wired |
| 11 | End-to-end, failure recovery, security tests | Report with real results |
| 12 | Final docs + delivery | Fresh-machine setup run-through |

Each phase ends with the §15.8 logging verification checklist and a `DEVELOPMENT_STATUS.md` update.

---

## 16. Windows prerequisites

- Windows 11 (or 10 22H2+), **8 GB RAM is enough for Phases 1–4 with the tuning in `DEPLOYMENT_GUIDE.md`; 16 GB recommended for the full system** (D-13/D-21), ~20 GB free disk, virtualisation enabled in BIOS
- **WSL 2 + Docker Desktop** (WSL2 backend)
- **JDK 21 LTS** (Temurin) — or 25 per D-01; `JAVA_HOME` set
- **Maven 3.9+** (or Gradle per D-02)
- **Node.js LTS + npm**, Angular CLI 22
- **Git** (+ GitHub account if you want a remote)
- IDE: IntelliJ IDEA and/or VS Code
- **Playwright browsers** (installed by Playwright Java on first run; Chromium)
- Anthropic API key + billing set up (kept in env vars / `.env`, never committed)
- SMTP credentials (e.g. Gmail app password) for Phase 9
- Windows power settings: prevent sleep during scheduled windows (or accept catch-up behaviour)

---

## 17. Open questions

See `DECISION_LOG.md`. Approved: D-01, D-02, D-03, D-10, D-12, D-14 and the later-phase defaults. Resolved in Phase 1: D-17 (build and verify in the AI workspace). Decided by me in Phase 2 within your delegation, please confirm or object: D-18 (Angular Material), D-22 (HS256 shared secret), D-23 (refresh token in sessionStorage), D-24 (first admin from `.env`), plus I-08…I-16. Decided by me in Phase 3 within your delegation, please confirm or object: D-26…D-36 and I-17…I-24 (Greenhouse/Lever as the first source, two-stage filtering, fingerprint deduplication, closing rules, plain-text storage, schedule/catch-up model, event-only link between scheduler and discovery, outbox, service tokens). Decided by me in Phase 4 within your delegation, please confirm or object: D-37…D-45 and I-25…I-29 (key handling, $10 cap and ledger, Haiku default, thin REST client instead of the SDK, structured outputs, code-computed score, evidence check, injection controls, worker pause/retry). Answered by you in Phase 4: D-21 (keep all services, run what a task needs) and D-07 ($10/month). Still open: D-13 (is the laptop awake at 09:00 / 18:00), D-19 (containerise Java services now or later), D-20 (git repository location).
