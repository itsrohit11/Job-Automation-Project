package com.jobautomation.discovery.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** Execution history of one discovery run. */
@Entity
@Table(name = "discovery_run")
public class DiscoveryRun {

  @Id
  @Column(length = 36, nullable = false)
  private String id;

  @Column(name = "user_id", length = 36, nullable = false)
  private String userId;

  @Enumerated(EnumType.STRING)
  @Column(name = "trigger_type", length = 10, nullable = false)
  private TriggerType triggerType;

  @Enumerated(EnumType.STRING)
  @Column(length = 10, nullable = false)
  private RunStatus status = RunStatus.RUNNING;

  @Column(name = "correlation_id", length = 64)
  private String correlationId;

  @Column(name = "schedule_run_id", length = 36)
  private String scheduleRunId;

  @Column(name = "started_at", nullable = false)
  private Instant startedAt;

  @Column(name = "finished_at")
  private Instant finishedAt;

  @Column(name = "duration_ms")
  private Long durationMs;

  @Column(name = "companies_total", nullable = false)
  private int companiesTotal;

  @Column(name = "companies_ok", nullable = false)
  private int companiesOk;

  @Column(name = "companies_failed", nullable = false)
  private int companiesFailed;

  @Column(name = "jobs_fetched", nullable = false)
  private int jobsFetched;

  @Column(name = "jobs_matched", nullable = false)
  private int jobsMatched;

  @Column(name = "jobs_new", nullable = false)
  private int jobsNew;

  @Column(name = "jobs_updated", nullable = false)
  private int jobsUpdated;

  @Column(name = "jobs_closed", nullable = false)
  private int jobsClosed;

  @Column(length = 500)
  private String message;

  protected DiscoveryRun() {}

  public DiscoveryRun(String userId, TriggerType triggerType, String correlationId, String scheduleRunId) {
    this.id = UUID.randomUUID().toString();
    this.userId = userId;
    this.triggerType = triggerType;
    this.correlationId = correlationId;
    this.scheduleRunId = scheduleRunId;
    this.startedAt = Instant.now();
  }

  public void setCompaniesTotal(int total) {
    this.companiesTotal = total;
  }

  public void add(CompanyOutcome o) {
    jobsFetched += o.fetched();
    jobsMatched += o.matched();
    jobsNew += o.newJobs();
    jobsUpdated += o.updatedJobs();
    jobsClosed += o.closedJobs();
    if (o.ok()) companiesOk++;
    else companiesFailed++;
  }

  /** Takes over the totals collected by the worker (the worker holds its own copy of the row). */
  public void copyCounters(DiscoveryRun other) {
    this.companiesTotal = other.companiesTotal;
    this.companiesOk = other.companiesOk;
    this.companiesFailed = other.companiesFailed;
    this.jobsFetched = other.jobsFetched;
    this.jobsMatched = other.jobsMatched;
    this.jobsNew = other.jobsNew;
    this.jobsUpdated = other.jobsUpdated;
    this.jobsClosed = other.jobsClosed;
  }

  public void finish(RunStatus status, String message) {
    this.status = status;
    this.finishedAt = Instant.now();
    this.durationMs = Duration.between(startedAt, finishedAt).toMillis();
    this.message = message == null ? null : message.substring(0, Math.min(message.length(), 500));
  }

  public String getId() { return id; }
  public String getUserId() { return userId; }
  public TriggerType getTriggerType() { return triggerType; }
  public RunStatus getStatus() { return status; }
  public String getCorrelationId() { return correlationId; }
  public String getScheduleRunId() { return scheduleRunId; }
  public Instant getStartedAt() { return startedAt; }
  public Instant getFinishedAt() { return finishedAt; }
  public Long getDurationMs() { return durationMs; }
  public int getCompaniesTotal() { return companiesTotal; }
  public int getCompaniesOk() { return companiesOk; }
  public int getCompaniesFailed() { return companiesFailed; }
  public int getJobsFetched() { return jobsFetched; }
  public int getJobsMatched() { return jobsMatched; }
  public int getJobsNew() { return jobsNew; }
  public int getJobsUpdated() { return jobsUpdated; }
  public int getJobsClosed() { return jobsClosed; }
  public String getMessage() { return message; }
}
