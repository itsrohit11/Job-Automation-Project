package com.jobautomation.analysis.application;

import com.jobautomation.analysis.claude.AnalysisSchema;
import com.jobautomation.analysis.claude.Assessment;
import com.jobautomation.analysis.claude.AssessmentValidator;
import com.jobautomation.analysis.claude.ClaudeClient;
import com.jobautomation.analysis.claude.ClaudeException;
import com.jobautomation.analysis.claude.InvalidResponseException;
import com.jobautomation.analysis.claude.PromptBuilder;
import com.jobautomation.analysis.claude.Scorer;
import com.jobautomation.analysis.claude.SkillEvidenceChecker;
import com.jobautomation.analysis.config.AiProperties;
import com.jobautomation.analysis.domain.AnalysisStatus;
import com.jobautomation.analysis.domain.JobAnalysis;
import com.jobautomation.analysis.domain.Repositories;
import com.jobautomation.analysis.messaging.AnalysisMessaging;
import com.jobautomation.common.messaging.OutboxService;
import com.jobautomation.common.web.CorrelationIds;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Takes queued analyses one at a time, asks Claude, checks and scores the answer in code, stores it and publishes
 * {@code JobAnalysisCompleted}. It never calls the model when the monthly cap would be passed, and it stops for a
 * while after an authentication / billing error or a rate limit instead of hammering the API.
 */
@Component
public class AnalysisWorker {

  private static final Logger log = LoggerFactory.getLogger(AnalysisWorker.class);
  /** Most analyses handled in one run of the poller, so one run cannot go on for hours. */
  private static final int MAX_PER_RUN = 25;

  public record Pause(String reason, Instant until) {}

  private final Repositories.JobAnalysisRepository analyses;
  private final JobClient jobs;
  private final ProfileClient profiles;
  private final ClaudeClient claude;
  private final BudgetService budget;
  private final AiProperties props;
  private final JsonMapper json;
  private final TransactionTemplate tx;
  private final OutboxService outbox;
  private final PromptBuilder promptBuilder;
  private final AssessmentValidator validator;
  private final Scorer scorer;
  private final JsonNode schema;

  private final AtomicBoolean running = new AtomicBoolean(false);
  private volatile Pause pause;
  private volatile boolean budgetBlockLogged;

  public AnalysisWorker(
      Repositories.JobAnalysisRepository analyses,
      JobClient jobs,
      ProfileClient profiles,
      ClaudeClient claude,
      BudgetService budget,
      AiProperties props,
      JsonMapper json,
      TransactionTemplate tx,
      OutboxService outbox) {
    this.analyses = analyses;
    this.jobs = jobs;
    this.profiles = profiles;
    this.claude = claude;
    this.budget = budget;
    this.props = props;
    this.json = json;
    this.tx = tx;
    this.outbox = outbox;
    this.promptBuilder = new PromptBuilder(json, props.getMaxDescriptionChars());
    this.validator = new AssessmentValidator(json, props.getMaxFieldChars());
    this.scorer = new Scorer(props.getStrongMatchScore(), props.getConsiderScore());
    this.schema = AnalysisSchema.schema(json);
  }

  /** The current pause, or null when the worker is running normally. */
  public Pause pause() {
    Pause p = pause;
    if (p != null && !p.until().isAfter(Instant.now())) {
      pause = null;
      return null;
    }
    return p;
  }

  @Scheduled(fixedDelayString = "${app.ai.poll-interval:5s}", initialDelayString = "10s")
  public void poll() {
    if (!props.isWorkerEnabled() || !running.compareAndSet(false, true)) return;
    try {
      drain();
    } catch (RuntimeException e) {
      log.atError().setCause(e).log("Analysis run stopped by an unexpected error");
    } finally {
      running.set(false);
    }
  }

  /** Public so tests can run the queue without waiting for the timer. Returns how many analyses were handled. */
  public int drain() {
    int handled = 0;
    while (handled < MAX_PER_RUN && pause() == null) {
      List<JobAnalysis> due = analyses.findTop5ByStatusAndNextAttemptAtLessThanEqualOrderByNextAttemptAtAsc(AnalysisStatus.PENDING, Instant.now());
      if (due.isEmpty()) break;
      boolean carryOn = processOne(due.get(0).getId());
      handled++;
      if (!carryOn) break;
    }
    return handled;
  }

  /** @return false when work must stop for now (the monthly cap would be passed) */
  boolean processOne(String analysisId) {
    JobAnalysis a = analyses.findById(analysisId).orElse(null);
    if (a == null || a.getStatus() != AnalysisStatus.PENDING) return true;
    String correlationId = CorrelationIds.newId();
    MDC.put(CorrelationIds.MDC_KEY, correlationId);
    try {
      JobClient.Job job;
      try {
        job = jobs.fetch(a.getJobId());
      } catch (UpstreamException e) {
        return upstreamProblem(a, e, "JOB");
      }
      if (!a.getUserId().equals(job.userId())) {
        analyses.save(failed(a, "JOB_MISMATCH", "The job does not belong to this user"));
        return true;
      }
      if ("CLOSED".equals(job.status())) {
        analyses.save(failed(a, "JOB_CLOSED", "The job was closed before it could be analysed"));
        return true;
      }
      a.updateJobInfo(job.title(), job.companyName(), job.applyUrl());

      ProfileClient.AnalysisProfile profile;
      try {
        profile = profiles.fetch(a.getUserId());
      } catch (UpstreamException e) {
        return upstreamProblem(a, e, "PROFILE");
      }
      if (profile.isEmpty()) {
        a.defer(Instant.now().plus(Duration.ofHours(1)), "PROFILE_EMPTY", "Add skills and work experience to your profile; this job is analysed afterwards");
        analyses.save(a);
        return true;
      }

      PromptBuilder.Prompt prompt = promptBuilder.build(job, profile);
      if (!budget.canAfford(prompt.system().length() + prompt.user().length())) {
        if (!budgetBlockLogged) {
          log.atWarn().addKeyValue("period", budget.period()).addKeyValue("spentUsd", budget.spent()).addKeyValue("budgetUsd", props.getMonthlyBudgetUsd()).log("Monthly Claude budget reached; analyses wait until next month or until the cap is raised");
          budgetBlockLogged = true;
        }
        return false;
      }
      budgetBlockLogged = false;

      ClaudeClient.Result result;
      try {
        result = claude.complete(prompt.system(), prompt.user(), schema);
      } catch (ClaudeException e) {
        return claudeProblem(a, e);
      }

      // The call is billed from here on: record it before anything else can go wrong.
      boolean usable = "end_turn".equals(result.stopReason());
      budget.record(a.getId(), result.inputTokens(), result.outputTokens(), result.stopReason(), result.durationMs(), usable);

      if ("refusal".equals(result.stopReason())) {
        analyses.save(failed(a, "REFUSED", "The model declined to assess this posting"));
        return true;
      }
      if ("max_tokens".equals(result.stopReason())) {
        analyses.save(failed(a, "TRUNCATED", "The answer was cut off; raise app.ai.max-output-tokens"));
        return true;
      }
      Assessment parsed;
      try {
        parsed = validator.parse(result.text());
      } catch (InvalidResponseException e) {
        return retryOrFail(a, "INVALID_RESPONSE", e.getMessage(), Duration.ofSeconds(30));
      }

      Assessment verified = SkillEvidenceChecker.verify(parsed, SkillEvidenceChecker.corpus(profile));
      double candidateYears = profile.totalYears() == null ? 0 : profile.totalYears();
      Scorer.Score score = scorer.score(verified, candidateYears);
      finish(a, verified, score, correlationId);
      log.atInfo().addKeyValue("jobId", a.getJobId()).addKeyValue("score", score.score()).addKeyValue("recommendation", score.recommendation()).addKeyValue("inputTokens", result.inputTokens()).addKeyValue("outputTokens", result.outputTokens()).log("Job analysed");
      return true;
    } finally {
      MDC.remove(CorrelationIds.MDC_KEY);
    }
  }

  private void finish(JobAnalysis a, Assessment assessment, Scorer.Score score, String correlationId) {
    String resultJson = json.writeValueAsString(resultDocument(assessment, score));
    tx.executeWithoutResult(
        status -> {
          JobAnalysis fresh = analyses.findById(a.getId()).orElseThrow();
          fresh.updateJobInfo(a.getJobTitle(), a.getCompanyName(), a.getApplyUrl());
          fresh.complete(score.score(), score.recommendation(), props.getModel(), props.getPromptVersion(), resultJson);
          analyses.save(fresh);
          outbox.enqueue(
              AnalysisMessaging.COMPLETED_EVENT,
              AnalysisMessaging.SCHEMA_VERSION,
              AnalysisMessaging.COMPLETED_KEY,
              correlationId,
              null,
              new AnalysisMessaging.JobAnalysisCompleted(fresh.getJobId(), fresh.getId(), score.score(), score.recommendation(), props.getModel(), props.getPromptVersion()));
        });
  }

  static Map<String, Object> resultDocument(Assessment a, Scorer.Score s) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("score", s.score());
    m.put("recommendation", s.recommendation());
    m.put("summary", a.summary());
    m.put("confidence", a.confidence());
    m.put("seniorityFit", a.seniorityFit());
    m.put("yearsRequired", a.yearsRequired());
    m.put("locationFit", a.locationFit());
    m.put("requiredSkills", a.requiredSkills());
    m.put("niceToHave", a.niceToHave());
    m.put("redFlags", a.redFlags());
    m.put("atsKeywords", a.atsKeywords());
    m.put("breakdown", s.breakdown());
    return m;
  }

  // ---- failure handling ----------------------------------------------------------------------------------

  private boolean upstreamProblem(JobAnalysis a, UpstreamException e, String what) {
    if (e.notFound()) {
      analyses.save(failed(a, what + "_GONE", e.getMessage()));
      return true;
    }
    return retryOrFail(a, what + "_UNAVAILABLE", e.getMessage(), Duration.ofMinutes(1));
  }

  private boolean claudeProblem(JobAnalysis a, ClaudeException e) {
    switch (e.kind()) {
      case AUTH, BILLING -> {
        Duration wait = props.getAuthPause();
        pause = new Pause(e.kind() == ClaudeException.Kind.AUTH ? "The Claude API key was rejected (check ANTHROPIC_API_KEY)" : "The Claude account has no credit left", Instant.now().plus(wait));
        a.defer(Instant.now().plus(wait), e.kind().name(), e.getMessage());
        analyses.save(a);
        log.atError().addKeyValue("kind", e.kind()).addKeyValue("status", e.httpStatus()).log("Claude calls paused");
        return true;
      }
      case BAD_REQUEST -> {
        analyses.save(failed(a, "BAD_REQUEST", e.getMessage()));
        return true;
      }
      default -> {
        Duration wait = e.retryAfter() != null ? e.retryAfter() : backoff(a.getAttempts());
        if (e.kind() == ClaudeException.Kind.RATE_LIMIT || e.kind() == ClaudeException.Kind.OVERLOADED) {
          pause = new Pause("Claude is rate limiting or overloaded; waiting", Instant.now().plus(wait.compareTo(Duration.ofMinutes(5)) > 0 ? Duration.ofMinutes(5) : wait));
        }
        return retryOrFail(a, e.kind().name(), e.getMessage(), wait);
      }
    }
  }

  private boolean retryOrFail(JobAnalysis a, String code, String message, Duration wait) {
    if (a.getAttempts() + 1 >= props.getMaxAttempts()) {
      analyses.save(failed(a, code, message + " (gave up after " + props.getMaxAttempts() + " attempts)"));
    } else {
      a.retryAt(Instant.now().plus(wait.compareTo(backoff(a.getAttempts())) > 0 ? wait : backoff(a.getAttempts())), code, message);
      analyses.save(a);
    }
    return true;
  }

  private Duration backoff(int attempts) {
    long factor = 1L << Math.min(Math.max(attempts, 0), 5);
    Duration d = props.getRetryBackoff().multipliedBy(factor);
    return d.compareTo(Duration.ofHours(1)) > 0 ? Duration.ofHours(1) : d;
  }

  private static JobAnalysis failed(JobAnalysis a, String code, String message) {
    a.fail(code, message);
    return a;
  }
}
