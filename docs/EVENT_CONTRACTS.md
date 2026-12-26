# EVENT CONTRACTS

**Status:** the platform pieces (topology, envelope, outbox, idempotent consumers, retry and dead-lettering) and the three Phase 3 events (`JobDiscoveryRequested`, `JobDiscovered`, `JobDiscoveryRunFinished`) are **implemented and verified**. Every event after them in the table is still the Phase 0 proposal.

## Topology
- One durable **topic exchange** `jobsearch.events`; routing key = event type (e.g. `job.discovered`).
- One durable queue **per consumer per event** (`<consumer>.<event>`), bound to the exchange.
- Each queue has a **dead-letter queue** `<queue>.dlq`. Defined in `infra/rabbitmq/definitions.json` and imported by the one-shot `rabbitmq-init` job (through the management API).
- **Phase 1 retry:** in-process listener retry (3 attempts, back-off 1 s then 2 s) and then dead-letter. TTL retry queues (10 s → 1 m → 5 m) are deferred until a service needs long delays.
- Messages persistent; publisher confirms on (`correlated`, `mandatory` + returns, so an unroutable message is an error, not silence); a listener that throws is retried twice more, then the message is dead-lettered (`default-requeue-rejected=false`).

## Envelope (all events)
```json
{
  "eventId": "uuid",
  "eventType": "JobDiscovered",
  "schemaVersion": 1,
  "occurredAt": "2026-11-01T17:00:00Z",
  "correlationId": "uuid",
  "causationId": "uuid-of-previous-event-or-null",
  "producer": "job-discovery-service",
  "payload": { }
}
```
Also sent as AMQP headers: `X-Correlation-Id`, `traceparent`. Schemas are versioned; additive changes keep the version, breaking changes bump `schemaVersion` and run in parallel until consumers migrate.

## Reliability rules
- **Producer (built, `libs/common-messaging`):** transactional outbox. `OutboxService.publish` must run inside the caller's database transaction (it refuses to run without one); the event row commits together with the state change. A relay (`OutboxRelay`, every 2 s) sends pending rows, waits for the broker's confirmation (5 s), then marks the row `SENT`; each failed attempt is logged as a warning (`Event could not be published`, with the reason, e.g. "unroutable: no queue is bound"), and after 10 failed attempts the row is marked `FAILED` and no longer retried. A broker that cannot be reached does not use up attempts; it is reported at most once a minute. Delivery is therefore **at least once**.
- **Consumer (built):** idempotent — `IdempotentConsumer` inserts `processed_event` with the key `<consumer>:<eventId>` in the same transaction as the side effect; a repeated event finds the key and is ignored (unit-tested; verified live through the scheduler ⇄ discovery round trip).
- Retries for transient failures; poison messages → DLQ; DLQ depth visible in the dashboard. Verified in Phase 1: a failing event is attempted 3 times, then lands in the DLQ with the main queue empty. Known limitation: malformed messages are also retried 3 times before dead-lettering.
- **`ApplicationSubmissionRequested` handling is never retried automatically** after the portal step begins (duplicate-application risk); failures emit `ApplicationSubmissionFailed`.
- Payloads carry IDs + the minimum data needed; large documents are fetched by reference, never embedded.

## Events

| Event | Producer | Consumers | Payload (v1) |
|---|---|---|---|
| SkeletonPinged (Phase 1 only) | skeleton-service | skeleton-service | `pingId, message, fail`; routing key `skeleton.pinged`, queue `skeleton.skeleton-pinged` |
| JobDiscoveryRequested ✔ | scheduler | job-discovery | `scheduleRunId, trigger (SCHEDULED/CATCHUP/MANUAL), userId, requestedAt`; routing key `job.discovery.requested`, queue `job-discovery.job-discovery-requested` |
| JobDiscovered ✔ | job-discovery | ai-analysis, company-intel | `jobId, companyName, title, location, source, externalId, url, postedAt, fingerprint, userId` (`userId` added in Phase 4, optional, schema v1 stays valid); routing key `job.discovered`, queues `ai-analysis.job-discovered` and `company-intelligence.job-discovered` (**no consumer yet**) |
| JobDiscoveryRunFinished ✔ (added in Phase 3) | job-discovery | scheduler | `scheduleRunId, discoveryRunId, status, companiesTotal, companiesOk, companiesFailed, jobsFetched, jobsMatched, jobsNew, message`; routing key `job.discovery.finished`, queue `scheduler.job-discovery-run-finished` |
| JobAnalysisCompleted ✔ | ai-analysis | resume, approval, notification | `jobId, analysisId, score, recommendation, modelId, promptVersion` |
| CompanyResearchCompleted | company-intel | approval | `jobId, companyId, reportId, availability(FULL/PARTIAL/UNAVAILABLE)` |
| ResumeGenerationCompleted | resume | approval, notification | `jobId, resumeVersionId, sha256, atsEstimate, validated(true)` |
| CoverLetterGenerationCompleted | resume | approval, notification | `jobId, coverLetterVersionId, sha256` |
| ApprovalRequested | approval | notification, tracking | `approvalId, jobId, snapshotId, resumeVersionId, coverLetterVersionId` |
| ApprovalChangesRequested | approval | resume | `approvalId, jobId, instructions` |
| ApprovalInvalidated | approval | notification, tracking, application | `approvalId, jobId, reason` |
| ApplicationApproved | approval | application, tracking | `approvalId, jobId, resumeVersionId, resumeSha256, coverLetterVersionId, coverLetterSha256, officialUrl` |
| ApplicationRejected | approval | tracking | `approvalId, jobId, reason` |
| ApplicationSubmissionRequested | application | application (internal worker), tracking | `attemptId, jobId, approvalId, confirmedAt` — emitted only after your final confirmation |
| ApplicationSubmitted | application | tracking, notification | `attemptId, jobId, portal, confirmationReference, evidenceRef, submittedAt` |
| ApplicationSubmissionFailed | application | tracking, notification | `attemptId, jobId, portal, reason, requiresManualAction` |

✔ = implemented in Phase 3. Additional internal events (`ProfileUpdated`, `PreferencesUpdated`) are only added when a consumer needs them (decision D-35).

## Tracing a workflow
Every event keeps the `correlationId` of the originating run (a discovery run ID or approval flow), so a single query across logs reconstructs the whole chain.

## Phase 3 as built

**Flow:** the scheduler's tick (every 30 s) finds a due slot → in one transaction it writes a `schedule_run` row (`REQUESTED`) and a `JobDiscoveryRequested` outbox row → the relay publishes → job-discovery consumes it, runs, and in one transaction stores its results and a `JobDiscoveryRunFinished` outbox row (plus one `JobDiscovered` row for **each new job**) → the scheduler consumes the finished event and fills in its history row. The `correlationId` of the scheduler run is on every event and in the logs of both services (verified: the same id appears in both).

**Rules that are visible to consumers**
- `JobDiscovered` is sent **only for a job that is new to the system**, never for an update or a job that came back; it carries no description. Fetch the job by id when you need it.
- If a run is already open when `JobDiscoveryRequested` arrives, job-discovery answers with a finished event whose `status` is `SKIPPED`; it never runs two at once.
- A request that gets no answer within 45 minutes is closed by the scheduler as `TIMED_OUT`. If the answer arrives later anyway, it still completes that row and replaces `TIMED_OUT` (by design; this exact case has no automated test).
- A run that was in progress when job-discovery was stopped can never finish: on the next start it is closed as `FAILED` ("Interrupted because the service was restarted") and the finished event is sent, so the scheduler's history does not wait for it.
- A finished event that does not belong to a scheduled request (a manual run from the Job Discovery screen has no `scheduleRunId`) is acknowledged and ignored by the scheduler.
- A consumer of `JobDiscovered` (Phases 4 and 5; ai-analysis already does) must tolerate a job that has been deleted since the event was sent (removing a company with "also delete its jobs" does this). Events already waiting in the two future consumer queues (16 per queue from one verification run) are kept until those services exist.
- Events are not deleted from the queues by anything in this phase; a dead-lettered message stays in its `.dlq` queue until you look at it in the RabbitMQ console.

> **Phase 2 note (2026-11-04):** `ProfileUpdated` and `PreferencesUpdated` are still design only. user-profile-service publishes no events yet: the first consumer arrives in Phase 3 (Job Discovery reads the preferences), and the transactional outbox is added with it. No contract above changed.

> **Phase 3 note (2026-11-04):** the transactional outbox is built and in use; `ProfileUpdated` and `PreferencesUpdated` are still design only.

## Phase 4 as built

**`JobAnalysisCompleted`** (routing key `job.analysis.completed`, producer ai-analysis-service via the outbox): `jobId, analysisId, score (0-100), recommendation (STRONG_MATCH | CONSIDER | SKIP), modelId, promptVersion`. It is sent once, when an analysis finishes successfully (never for FAILED/REFUSED/TRUNCATED jobs), in the same transaction that stores the result. Queues: `resume.job-analysis-completed`, `approval.job-analysis-completed`, `notification.job-analysis-completed` (each with a `.dlq`); they collect events until those services exist (re-run `docker start -a ja-rabbitmq-init` once to create them).

**Consumer side:** ai-analysis consumes `JobDiscovered` from `ai-analysis.job-discovered`. The event only inserts a PENDING row in `job_analysis` (unique per `jobId`, so a repeated event is harmless); a separate worker later fetches the job and a minimal profile and calls Claude. A deleted job is skipped; an empty profile defers the row one hour; a budget block leaves it PENDING.
