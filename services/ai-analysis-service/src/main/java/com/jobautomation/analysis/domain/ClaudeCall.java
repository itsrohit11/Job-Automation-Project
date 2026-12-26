package com.jobautomation.analysis.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;

/**
 * Ledger entry: one row per call that reached Claude and was billed (or may have been). The monthly cap is
 * enforced from the sum of {@code cost_usd}. Holds no prompt or response text.
 */
@Entity
@Table(name = "claude_call")
public class ClaudeCall extends BaseEntity {

  /** UTC month, "2026-11". */
  @Column(nullable = false, length = 7)
  private String period;

  @Column(name = "analysis_id", length = 36)
  private String analysisId;

  @Column(name = "model_id", nullable = false, length = 80)
  private String modelId;

  @Column(name = "input_tokens", nullable = false)
  private long inputTokens;

  @Column(name = "output_tokens", nullable = false)
  private long outputTokens;

  @Column(name = "cost_usd", nullable = false, precision = 12, scale = 6)
  private BigDecimal costUsd;

  @Column(name = "stop_reason", length = 30)
  private String stopReason;

  @Column(name = "http_status")
  private Integer httpStatus;

  @Column(name = "duration_ms")
  private Long durationMs;

  @Column(nullable = false)
  private boolean success;

  protected ClaudeCall() {}

  public ClaudeCall(String period, String analysisId, String modelId, long inputTokens, long outputTokens, BigDecimal costUsd, String stopReason, Integer httpStatus, Long durationMs, boolean success) {
    super(null);
    this.period = period;
    this.analysisId = analysisId;
    this.modelId = modelId;
    this.inputTokens = inputTokens;
    this.outputTokens = outputTokens;
    this.costUsd = costUsd;
    this.stopReason = stopReason;
    this.httpStatus = httpStatus;
    this.durationMs = durationMs;
    this.success = success;
  }

  public String getPeriod() { return period; }
  public String getAnalysisId() { return analysisId; }
  public String getModelId() { return modelId; }
  public long getInputTokens() { return inputTokens; }
  public long getOutputTokens() { return outputTokens; }
  public BigDecimal getCostUsd() { return costUsd; }
  public String getStopReason() { return stopReason; }
  public Integer getHttpStatus() { return httpStatus; }
  public Long getDurationMs() { return durationMs; }
  public boolean isSuccess() { return success; }
}
