package com.jobautomation.discovery.application;

import com.jobautomation.common.messaging.OutboxService;
import com.jobautomation.common.web.ApiException;
import com.jobautomation.common.web.CorrelationIds;
import com.jobautomation.discovery.domain.CompanyOutcome;
import com.jobautomation.discovery.domain.DiscoveryRun;
import com.jobautomation.discovery.domain.Repositories.DiscoveryRunRepository;
import com.jobautomation.discovery.domain.Repositories.WatchlistRepository;
import com.jobautomation.discovery.domain.RunStatus;
import com.jobautomation.discovery.domain.TriggerType;
import com.jobautomation.discovery.domain.WatchlistCompany;
import com.jobautomation.discovery.config.DiscoveryProperties;
import com.jobautomation.discovery.matching.JobFilter;
import com.jobautomation.discovery.matching.SearchCriteria;
import com.jobautomation.discovery.messaging.DiscoveryMessaging;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Starts and executes discovery runs. A run is created (status RUNNING) in the database first, then executed in the
 * background by a single worker thread, so callers never wait for the job boards. The result is recorded in the run
 * history and announced with a JobDiscoveryRunFinished event.
 */
@Service
public class DiscoveryService {

  private static final Logger log = LoggerFactory.getLogger(DiscoveryService.class);

  private final DiscoveryRunRepository runs;
  private final WatchlistRepository watchlist;
  private final PreferencesClient preferences;
  private final CompanyScanner scanner;
  private final OutboxService outbox;
  private final TransactionTemplate tx;
  private final ExecutorService executor;
  private final DiscoveryProperties properties;

  public DiscoveryService(
      DiscoveryRunRepository runs,
      WatchlistRepository watchlist,
      PreferencesClient preferences,
      CompanyScanner scanner,
      OutboxService outbox,
      TransactionTemplate tx,
      ExecutorService discoveryExecutor,
      DiscoveryProperties properties) {
    this.runs = runs;
    this.watchlist = watchlist;
    this.preferences = preferences;
    this.scanner = scanner;
    this.outbox = outbox;
    this.tx = tx;
    this.executor = discoveryExecutor;
    this.properties = properties;
  }

  /** Manual run from the screen: refused with 409 while another run is in progress. */
  public DiscoveryRun startManual(String userId) {
    if (isBusy(userId)) {
      throw new ApiException(HttpStatus.CONFLICT, "RUN_IN_PROGRESS", "A discovery run is already in progress. Wait for it to finish.");
    }
    DiscoveryRun run = tx.execute(s -> runs.save(new DiscoveryRun(userId, TriggerType.MANUAL, CorrelationIds.resolve(CorrelationIds.current()), null)));
    submit(run.getId());
    return run;
  }

  /**
   * Run requested by the scheduler (an event). Call inside the consumer's transaction. When a run is already in
   * progress the request is recorded as SKIPPED and answered, so the scheduler never waits for a reply that
   * will not come.
   */
  public void startFromEvent(DiscoveryMessaging.JobDiscoveryRequested request, String correlationId) {
    TriggerType trigger = parseTrigger(request.trigger());
    DiscoveryRun run = new DiscoveryRun(request.userId(), trigger, correlationId, request.scheduleRunId());
    if (isBusy(request.userId())) {
      run.finish(RunStatus.SKIPPED, "Another discovery run was still in progress");
      runs.save(run);
      announce(run);
      return;
    }
    runs.save(run);
    submitAfterCommit(run.getId());
  }

  /** Runs that were in progress when the service stopped can never finish: close them and tell the scheduler. */
  @EventListener(ApplicationReadyEvent.class)
  public void recoverInterruptedRuns() {
    List<DiscoveryRun> stale = runs.findByStatus(RunStatus.RUNNING);
    for (DiscoveryRun run : stale) {
      tx.executeWithoutResult(s -> {
        DiscoveryRun r = runs.findById(run.getId()).orElseThrow();
        r.finish(RunStatus.FAILED, "Interrupted because the service was restarted");
        runs.save(r);
        announce(r);
      });
      log.atWarn().addKeyValue("runId", run.getId()).log("Run interrupted by a restart was closed");
    }
  }

  private boolean isBusy(String userId) {
    return runs.findByStatus(RunStatus.RUNNING).stream()
        .filter(r -> r.getUserId().equals(userId))
        .anyMatch(r -> Duration.between(r.getStartedAt(), Instant.now()).compareTo(properties.getStaleRunAfter()) < 0);
  }

  private static TriggerType parseTrigger(String t) {
    try {
      return TriggerType.valueOf(t);
    } catch (RuntimeException e) {
      return TriggerType.SCHEDULED;
    }
  }

  /** Hands the run to the worker once the transaction that created it has committed. */
  private void submitAfterCommit(String runId) {
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            @Override
            public void afterCommit() {
              submit(runId);
            }
          });
    } else {
      submit(runId);
    }
  }

  private void submit(String runId) {
    try {
      executor.execute(() -> runSafely(runId));
    } catch (RejectedExecutionException e) {
      log.atError().addKeyValue("runId", runId).log("Run could not be started: the worker is shutting down");
    }
  }

  private void runSafely(String runId) {
    DiscoveryRun run = runs.findById(runId).orElse(null);
    if (run == null) return;
    MDC.put(CorrelationIds.MDC_KEY, run.getCorrelationId() != null ? run.getCorrelationId() : CorrelationIds.newId());
    try {
      log.atInfo().addKeyValue("runId", runId).addKeyValue("trigger", run.getTriggerType()).log("Discovery run started");
      execute(run);
    } catch (RuntimeException e) {
      log.atError().addKeyValue("runId", runId).setCause(e).log("Discovery run failed unexpectedly");
      finish(runId, RunStatus.FAILED, "Unexpected error: " + e.getClass().getSimpleName(), null);
    } finally {
      MDC.remove(CorrelationIds.MDC_KEY);
    }
  }

  private void execute(DiscoveryRun run) {
    SearchCriteria criteria;
    try {
      criteria = preferences.fetch(run.getUserId());
    } catch (PreferencesClient.Unavailable e) {
      finish(run.getId(), RunStatus.FAILED, e.getMessage(), null);
      return;
    }
    if (criteria.roles().isEmpty()) {
      finish(run.getId(), RunStatus.SKIPPED, "No job roles are enabled in your Job Preferences. Enable at least one role.", null);
      return;
    }
    List<WatchlistCompany> companies = watchlist.findByUserIdAndEnabledTrueOrderByNameAsc(run.getUserId());
    if (companies.isEmpty()) {
      finish(run.getId(), RunStatus.SKIPPED, "Your watchlist has no enabled companies. Add a company on the Company Watchlist screen.", null);
      return;
    }
    run.setCompaniesTotal(companies.size());
    JobFilter filter = new JobFilter(criteria);
    for (WatchlistCompany company : companies) {
      CompanyOutcome outcome = scanner.scan(run, company, filter);
      run.add(outcome);
    }
    RunStatus status = run.getCompaniesFailed() == 0 ? RunStatus.SUCCEEDED : run.getCompaniesOk() == 0 ? RunStatus.FAILED : RunStatus.PARTIAL;
    String message =
        status == RunStatus.SUCCEEDED
            ? null
            : run.getCompaniesFailed() + " of " + companies.size() + " companies could not be read. See the details of the run.";
    finish(run.getId(), status, message, run);
  }

  /** Writes the final state and the finished event in one transaction. {@code counters} carries the totals, if any. */
  private void finish(String runId, RunStatus status, String message, DiscoveryRun counters) {
    tx.executeWithoutResult(s -> {
      DiscoveryRun r = runs.findById(runId).orElseThrow();
      if (counters != null) {
        r.copyCounters(counters);
      }
      r.finish(status, message);
      runs.save(r);
      announce(r);
    });
    log.atInfo()
        .addKeyValue("runId", runId)
        .addKeyValue("status", status)
        .addKeyValue("message", message)
        .log("Discovery run finished");
  }

  private void announce(DiscoveryRun r) {
    outbox.enqueue(
        DiscoveryMessaging.FINISHED_EVENT,
        DiscoveryMessaging.SCHEMA_VERSION,
        DiscoveryMessaging.FINISHED_KEY,
        r.getCorrelationId(),
        null,
        new DiscoveryMessaging.JobDiscoveryRunFinished(
            r.getScheduleRunId(),
            r.getId(),
            r.getStatus().name(),
            r.getCompaniesTotal(),
            r.getCompaniesOk(),
            r.getCompaniesFailed(),
            r.getJobsFetched(),
            r.getJobsMatched(),
            r.getJobsNew(),
            r.getMessage()));
  }
}
