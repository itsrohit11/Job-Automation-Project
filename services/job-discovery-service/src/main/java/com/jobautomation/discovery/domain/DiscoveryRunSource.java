package com.jobautomation.discovery.domain;

import com.jobautomation.discovery.sources.SourceType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

/** Execution history of one company within a run. */
@Entity
@Table(name = "discovery_run_source")
public class DiscoveryRunSource {

  @Id
  @Column(length = 36, nullable = false)
  private String id;

  @Column(name = "run_id", length = 36, nullable = false)
  private String runId;

  @Column(name = "company_id", length = 36)
  private String companyId;

  @Column(name = "company_name", length = 200, nullable = false)
  private String companyName;

  @Enumerated(EnumType.STRING)
  @Column(name = "source_type", length = 20, nullable = false)
  private SourceType sourceType;

  @Column(name = "board_token", length = 100, nullable = false)
  private String boardToken;

  @Column(length = 10, nullable = false)
  private String status;

  @Column(nullable = false)
  private int fetched;

  @Column(nullable = false)
  private int matched;

  @Column(name = "new_jobs", nullable = false)
  private int newJobs;

  @Column(name = "updated_jobs", nullable = false)
  private int updatedJobs;

  @Column(name = "closed_jobs", nullable = false)
  private int closedJobs;

  /** JSON object: rejection reason → count, e.g. {"ROLE":701,"LOCATION":12}. */
  @Column(name = "rejected_json", length = 1000)
  private String rejectedJson;

  @Column(name = "error_message", length = 500)
  private String errorMessage;

  @Column(name = "duration_ms")
  private Long durationMs;

  protected DiscoveryRunSource() {}

  public DiscoveryRunSource(String runId, WatchlistCompany company, CompanyOutcome o, String rejectedJson, long durationMs) {
    this.id = UUID.randomUUID().toString();
    this.runId = runId;
    this.companyId = company.getId();
    this.companyName = company.getName();
    this.sourceType = company.getSourceType();
    this.boardToken = company.getBoardToken();
    this.status = o.ok() ? "OK" : "FAILED";
    this.fetched = o.fetched();
    this.matched = o.matched();
    this.newJobs = o.newJobs();
    this.updatedJobs = o.updatedJobs();
    this.closedJobs = o.closedJobs();
    this.rejectedJson = rejectedJson;
    this.errorMessage = o.error() == null ? null : o.error().substring(0, Math.min(o.error().length(), 500));
    this.durationMs = durationMs;
  }

  public String getId() { return id; }
  public String getRunId() { return runId; }
  public String getCompanyId() { return companyId; }
  public String getCompanyName() { return companyName; }
  public SourceType getSourceType() { return sourceType; }
  public String getBoardToken() { return boardToken; }
  public String getStatus() { return status; }
  public int getFetched() { return fetched; }
  public int getMatched() { return matched; }
  public int getNewJobs() { return newJobs; }
  public int getUpdatedJobs() { return updatedJobs; }
  public int getClosedJobs() { return closedJobs; }
  public String getRejectedJson() { return rejectedJson; }
  public String getErrorMessage() { return errorMessage; }
  public Long getDurationMs() { return durationMs; }
}
