package com.jobautomation.analysis.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;

/** The AI assessment of one job for one user. One row per job; re-analysis overwrites it. */
@Entity
@Table(name = "job_analysis")
public class JobAnalysis extends BaseEntity {

  @Column(name = "user_id", nullable = false, length = 36)
  private String userId;

  @Column(name = "job_id", nullable = false, length = 36, unique = true)
  private String jobId;

  @Column(name = "job_title", length = 300)
  private String jobTitle;

  @Column(name = "company_name", length = 200)
  private String companyName;

  @Column(name = "apply_url", length = 1000)
  private String applyUrl;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 10)
  private AnalysisStatus status = AnalysisStatus.PENDING;

  @Column(nullable = false)
  private int attempts;

  @Column(name = "next_attempt_at", nullable = false)
  private Instant nextAttemptAt;

  @Column
  private Integer score;

  @Column(length = 20)
  private String recommendation;

  @Column(name = "model_id", length = 80)
  private String modelId;

  @Column(name = "prompt_version", length = 20)
  private String promptVersion;

  /** The validated assessment plus the score breakdown, as JSON text. Shown as text only, never as HTML. */
  @Column(name = "result_json", columnDefinition = "MEDIUMTEXT")
  private String resultJson;

  @Column(name = "error_code", length = 40)
  private String errorCode;

  @Column(name = "error_message", length = 500)
  private String errorMessage;

  @Column(name = "completed_at")
  private Instant completedAt;

  protected JobAnalysis() {}

  public JobAnalysis(String userId, String jobId, String jobTitle, String companyName, String applyUrl) {
    super(null);
    this.userId = userId;
    this.jobId = jobId;
    this.jobTitle = trim(jobTitle, 300);
    this.companyName = trim(companyName, 200);
    this.applyUrl = trim(applyUrl, 1000);
    this.nextAttemptAt = Instant.now();
  }

  public void complete(int score, String recommendation, String modelId, String promptVersion, String resultJson) {
    this.status = AnalysisStatus.DONE;
    this.score = score;
    this.recommendation = recommendation;
    this.modelId = modelId;
    this.promptVersion = promptVersion;
    this.resultJson = resultJson;
    this.errorCode = null;
    this.errorMessage = null;
    this.completedAt = Instant.now();
    touch();
  }

  /** Wait and try again later. */
  public void retryAt(Instant when, String code, String message) {
    this.attempts++;
    this.nextAttemptAt = when;
    this.errorCode = code;
    this.errorMessage = trim(message, 500);
    touch();
  }

  /** Wait without using up an attempt (for example until you have filled in your profile). */
  public void defer(Instant when, String code, String message) {
    this.nextAttemptAt = when;
    this.errorCode = code;
    this.errorMessage = trim(message, 500);
    touch();
  }

  public void fail(String code, String message) {
    this.attempts++;
    this.status = AnalysisStatus.FAILED;
    this.errorCode = code;
    this.errorMessage = trim(message, 500);
    touch();
  }

  /** Put a finished or failed analysis back into the queue. */
  public void requeue() {
    this.status = AnalysisStatus.PENDING;
    this.attempts = 0;
    this.nextAttemptAt = Instant.now();
    this.errorCode = null;
    this.errorMessage = null;
    touch();
  }

  public void updateJobInfo(String jobTitle, String companyName, String applyUrl) {
    this.jobTitle = trim(jobTitle, 300);
    this.companyName = trim(companyName, 200);
    this.applyUrl = trim(applyUrl, 1000);
  }

  private static String trim(String s, int max) {
    if (s == null) return null;
    return s.length() <= max ? s : s.substring(0, max);
  }

  public String getUserId() { return userId; }
  public String getJobId() { return jobId; }
  public String getJobTitle() { return jobTitle; }
  public String getCompanyName() { return companyName; }
  public String getApplyUrl() { return applyUrl; }
  public AnalysisStatus getStatus() { return status; }
  public int getAttempts() { return attempts; }
  public Instant getNextAttemptAt() { return nextAttemptAt; }
  public Integer getScore() { return score; }
  public String getRecommendation() { return recommendation; }
  public String getModelId() { return modelId; }
  public String getPromptVersion() { return promptVersion; }
  public String getResultJson() { return resultJson; }
  public String getErrorCode() { return errorCode; }
  public String getErrorMessage() { return errorMessage; }
  public Instant getCompletedAt() { return completedAt; }
}
