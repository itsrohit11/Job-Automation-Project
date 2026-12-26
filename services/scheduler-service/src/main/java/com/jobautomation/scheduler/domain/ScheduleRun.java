package com.jobautomation.scheduler.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Execution history of one planned slot or manual run. */
@Entity
@Table(name = "schedule_run")
public class ScheduleRun {

  @Id
  @Column(length = 36, nullable = false)
  private String id;

  @Column(name = "schedule_id", length = 36, nullable = false)
  private String scheduleId;

  @Column(name = "slot_at")
  private Instant slotAt;

  @Enumerated(EnumType.STRING)
  @Column(name = "trigger_type", length = 10, nullable = false)
  private TriggerType triggerType;

  @Enumerated(EnumType.STRING)
  @Column(length = 10, nullable = false)
  private RunStatus status;

  @Column(name = "requested_at", nullable = false)
  private Instant requestedAt;

  @Column(name = "finished_at")
  private Instant finishedAt;

  @Column(name = "correlation_id", length = 64)
  private String correlationId;

  @Column(name = "discovery_run_id", length = 36)
  private String discoveryRunId;

  @Column(name = "companies_ok")
  private Integer companiesOk;

  @Column(name = "companies_failed")
  private Integer companiesFailed;

  @Column(name = "jobs_fetched")
  private Integer jobsFetched;

  @Column(name = "jobs_matched")
  private Integer jobsMatched;

  @Column(name = "jobs_new")
  private Integer jobsNew;

  @Column(length = 500)
  private String message;

  protected ScheduleRun() {}

  public ScheduleRun(String scheduleId, Instant slotAt, TriggerType triggerType, RunStatus status, String correlationId, String message) {
    this.id = UUID.randomUUID().toString();
    this.scheduleId = scheduleId;
    this.slotAt = slotAt;
    this.triggerType = triggerType;
    this.status = status;
    this.requestedAt = Instant.now();
    this.finishedAt = status.isFinal() ? this.requestedAt : null;
    this.correlationId = correlationId;
    this.message = message;
  }

  public void complete(RunStatus status, String discoveryRunId, Integer companiesOk, Integer companiesFailed, Integer jobsFetched, Integer jobsMatched, Integer jobsNew, String message) {
    this.status = status;
    this.finishedAt = Instant.now();
    this.discoveryRunId = discoveryRunId;
    this.companiesOk = companiesOk;
    this.companiesFailed = companiesFailed;
    this.jobsFetched = jobsFetched;
    this.jobsMatched = jobsMatched;
    this.jobsNew = jobsNew;
    this.message = message == null ? null : message.substring(0, Math.min(message.length(), 500));
  }

  public String getId() { return id; }
  public String getScheduleId() { return scheduleId; }
  public Instant getSlotAt() { return slotAt; }
  public TriggerType getTriggerType() { return triggerType; }
  public RunStatus getStatus() { return status; }
  public Instant getRequestedAt() { return requestedAt; }
  public Instant getFinishedAt() { return finishedAt; }
  public String getCorrelationId() { return correlationId; }
  public String getDiscoveryRunId() { return discoveryRunId; }
  public Integer getCompaniesOk() { return companiesOk; }
  public Integer getCompaniesFailed() { return companiesFailed; }
  public Integer getJobsFetched() { return jobsFetched; }
  public Integer getJobsMatched() { return jobsMatched; }
  public Integer getJobsNew() { return jobsNew; }
  public String getMessage() { return message; }
}
