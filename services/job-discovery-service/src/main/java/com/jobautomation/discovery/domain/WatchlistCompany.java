package com.jobautomation.discovery.domain;

import com.jobautomation.discovery.sources.SourceType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;

/** A company whose public job board is checked on every run. */
@Entity
@Table(name = "watchlist_company")
public class WatchlistCompany extends BaseEntity {

  @Column(name = "user_id", length = 36, nullable = false)
  private String userId;

  @Column(length = 200, nullable = false)
  private String name;

  @Enumerated(EnumType.STRING)
  @Column(name = "source_type", length = 20, nullable = false)
  private SourceType sourceType;

  @Column(name = "board_token", length = 100, nullable = false)
  private String boardToken;

  @Column(nullable = false)
  private boolean enabled = true;

  @Column(length = 500)
  private String notes;

  @Column(name = "last_checked_at")
  private Instant lastCheckedAt;

  @Column(name = "last_status", length = 10)
  private String lastStatus;

  @Column(name = "last_error", length = 500)
  private String lastError;

  @Column(name = "last_job_count")
  private Integer lastJobCount;

  protected WatchlistCompany() {}

  public WatchlistCompany(String userId, String name, SourceType sourceType, String boardToken, String notes) {
    super(null);
    this.userId = userId;
    this.name = name;
    this.sourceType = sourceType;
    this.boardToken = boardToken;
    this.notes = notes;
  }

  public void update(String name, boolean enabled, String notes) {
    this.name = name;
    this.enabled = enabled;
    this.notes = notes;
    touch();
  }

  public void recordCheck(boolean ok, String error, Integer jobCount) {
    this.lastCheckedAt = Instant.now();
    this.lastStatus = ok ? "OK" : "FAILED";
    this.lastError = ok ? null : truncate(error, 500);
    this.lastJobCount = jobCount;
    touch();
  }

  static String truncate(String s, int max) {
    return s == null ? null : s.substring(0, Math.min(s.length(), max));
  }

  public String getUserId() { return userId; }
  public String getName() { return name; }
  public SourceType getSourceType() { return sourceType; }
  public String getBoardToken() { return boardToken; }
  public boolean isEnabled() { return enabled; }
  public String getNotes() { return notes; }
  public Instant getLastCheckedAt() { return lastCheckedAt; }
  public String getLastStatus() { return lastStatus; }
  public String getLastError() { return lastError; }
  public Integer getLastJobCount() { return lastJobCount; }
}
