# LOGGING & MONITORING ARCHITECTURE

Logging is built in Phase 1 and verified at the end of every phase (checklist in §6). Execution history (layer 2) exists for job discovery and the scheduler since Phase 3 (see the end of this document).

## 1. Layers
1. **Application logs** — SLF4J + Logback in every service, shared `logback-spring.xml` in `libs/common-logging`. JSON (Spring Boot's built-in `logstash` structured format) to console and to files; every String value passes through `SecretMasker`. *Implemented and verified in Phase 1.*
2. **Execution history (database)** — per-domain tables for JOB_DISCOVERY, AI_ANALYSIS, RESUME_GENERATION, APPLICATION_AUTOMATION with the fields listed in the spec (§15.5). Powers the Angular *System Logs* screen without needing a log stack.
3. **Optional centralised search** — Grafana Loki + Grafana Alloy (log shipper; Promtail is being superseded) + Grafana, in a Compose profile `observability` (off by default, roughly 1 GB RAM when running). Recommended over ELK for a laptop. Decision D-14.
4. **Tracing** — Micrometer Tracing with the OpenTelemetry bridge. Trace data is kept via log correlation first; a trace backend (Tempo/Zipkin) only if you want it later.

## 2. Log format (JSON)
As produced (verified): `@timestamp, message, logger_name, thread_name, level, correlationId, traceId, spanId, stack_trace` plus structured key-values added per log statement (e.g. `method`, `path`, `status`, `durationMs`, `eventId`, `pingId`).

## 3. Correlation
- Gateway creates `X-Correlation-Id` (or accepts a valid one), puts it in MDC, forwards it.
- Servlet/WebFlux filter in `common-web` → MDC; Feign/RestClient interceptor → outgoing header; RabbitMQ publisher/consumer interceptors → message headers → MDC; Claude and Playwright calls log the ID.
- Scheduled/background jobs generate a new ID per run and use it as the event `correlationId`.

## 4. Levels and content
TRACE/DEBUG for dev; INFO for lifecycle and business events; WARN for recoverable issues (retries, source failures); ERROR for failures with stack trace. Logged: startup/shutdown, inbound/outbound HTTP, DB errors, MQ publish/consume, scheduler runs, Claude call **metadata** (model, tokens, duration, status — no prompt bodies by default), discovery, research, resume/PDF generation, approvals, Playwright steps, submission attempts, email delivery, auth failures, unexpected exceptions.

**Never logged:** passwords, API keys, tokens, cookies, full resume/PII content, government IDs. A masking converter in `common-logging` redacts known patterns (Authorization headers, `apiKey`, `password`, email/phone in free text) and is covered by a unit test.

## 5. Storage, rotation, access
- Per-service files under a configurable `LOG_DIR` (default `./logs/<service>/`): `app.log` and `error.log` (ERROR only). Verified.
- Daily rolling + `maxFileSize` + `maxHistory` (default 14 days) + `totalSizeCap` so logs cannot grow unbounded.
- Logs directory excluded from git; OS-level permissions restricted to your user. The gateway protects any log-viewing endpoint with ADMIN role.

## 6. Verification checklist (run at the end of every phase; results recorded in DEVELOPMENT_STATUS.md)
1. Logs are generated for each running service.
2. Level changes take effect.
3. A forced exception appears with stack trace.
4. One request's correlation ID appears in gateway → service → event consumer logs.
5. A simulated external API failure (Claude/source) is recorded.
6. A forced RabbitMQ failure is traceable to the DLQ.
7. Sensitive-data masking test passes.
8. Log rotation/size cap demonstrated with a small test config.
9. Execution-history rows exist for the workflow exercised.

## 7. Frontend
Angular HTTP interceptor attaches/reads correlation IDs, a global `ErrorHandler` and interceptor map failures (HTTP errors, timeouts, 401/403, PDF preview, submission failures) to friendly messages while showing the correlation ID so you can find the backend log entry.

## Phase 1 verification record (2026-11-02)
Items 1–8 of the checklist below passed in the AI workspace (details in `DEVELOPMENT_STATUS.md`); item 9 (execution history) is not applicable until Phases 3–8. Rotation was shown with a 40 KB file limit and a 200 KB cap: files roll to gzip, older archives are pruned to stay under the cap.

## Phase 2 additions (2026-11-04)

- **Security events are logged without secrets:** `Login succeeded` / `Login failed` (with the user id or a failure reason, never the password), `Login rejected: account is locked`, refresh-token reuse, first-start administrator creation. Verified by `verify-phase2.mjs`: the admin password, `JWT_SECRET`, BCrypt hashes and **every access and refresh token the test saw** are absent from `app.log`, `error.log` and the console output of all four services.
- **Profile data is not logged:** item logs carry the section name and the item id only (`Profile item created`, `section="education" itemId=…`), never names, e-mail addresses or resume text.
- **Correlation and trace id** now also cross the security filter: the gateway's correlation filter runs *before* authentication, so even a 401 carries a correlation id in the response header and the error body (verified).
- **Angular:** the HTTP error interceptor logs `[http-error]` to the browser console with method, URL, status and correlation id only — no headers, bodies or tokens. Validation (400) and conflict (409) answers are shown by the form that sent the data, not as toasts.
- Checklist items 1–8 were re-run implicitly by the Phase 2 end-to-end script (logs generated, forced failures traced, masking, correlation); item 9 (execution history) is still not applicable until Phases 3–8.

## Phase 3 additions (2026-11-04)

- **Execution history is real now (checklist item 9).** `discovery_run` and `discovery_run_source` (job_db) record every run with its trigger, status, counters, duration, correlation id and — per company — what was read, kept, closed and **why jobs were rejected**; `schedule_run` (scheduler_db) records every planned slot and manual request. The Angular *System Logs* screen reads both (runs, per-company details, scheduled runs on their own tab). History rows are never deleted by the application.
- **What job discovery logs** (all JSON, with `correlationId`): `Discovery run started` / `Discovery run finished` (run id, trigger, status, counters), `Company checked` (company, source, ok, fetched, matched, new, updated, closed, durationMs), `Board could not be read` at WARN (company, error kind, reason — the failure of an external system, item 5 of the checklist), `Board returned no jobs: not closing N stored jobs` at WARN, `Company added to / removed from the watchlist`, `Request rejected: <CODE>` at WARN for 4xx answers, `Run interrupted by a restart was closed` at WARN, and ERROR with a stack trace for anything unexpected.
- **What the messaging library logs:** `Event published` (event id, type, routing key), `Event could not be published` at WARN with the reason (for example no queue bound), `Broker not reachable; pending events will be sent when it is back` at most once a minute, `Event received` in the consumers, and `Old sent outbox events removed` once an hour at most.
- **Correlation across services (checklist item 4):** a scheduled run creates a correlation id; it is stored on the history row, sent as the event's `correlationId` and AMQP header, restored in the consumer, and stored on the discovery run. `verify-phase3.mjs` checks that the same id appears in the scheduler's and job-discovery's `app.log`.
- **Nothing sensitive is logged:** none of the log statements of the new code includes a job description (they carry counts, company names and ids; checked in the code), and no token, password or secret is logged. `verify-phase3.mjs` scans every log file for the JWT secret, the admin and all service passwords and for JWT-shaped strings: none found. After the final test series (several hundred requests) the same scan was repeated by hand with the same result.
- **Known noise, not a defect:** `Ignoring onDemand update due to rate limiter` (Eureka client, WARN) and the one-time `Spring Cloud LoadBalancer is currently working with the default cache` warning appear in every service. Eureka client `ERROR` lines in `error.log` come from restarts of the registry or of the service itself.
- **Checklist (Phase 3):** items 1, 3, 4, 5, 6, 7, 9 re-exercised or newly exercised by the Phase 3 scripts; item 2 (level override) and item 8 (rotation) are unchanged since Phase 1 and were not re-run.
