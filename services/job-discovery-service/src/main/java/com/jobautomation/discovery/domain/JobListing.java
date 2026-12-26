package com.jobautomation.discovery.domain;

import com.jobautomation.discovery.sources.SourceType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Where a job was seen: the board, the posting's own id and URL. */
@Entity
@Table(name = "job_listing")
public class JobListing {

  @Id
  @Column(length = 36, nullable = false)
  private String id;

  @Column(name = "job_id", length = 36, nullable = false)
  private String jobId;

  @Enumerated(EnumType.STRING)
  @Column(name = "source_type", length = 20, nullable = false)
  private SourceType sourceType;

  @Column(name = "board_token", length = 100, nullable = false)
  private String boardToken;

  @Column(name = "external_id", length = 100, nullable = false)
  private String externalId;

  @Column(length = 1000, nullable = false)
  private String url;

  @Column(name = "source_updated_at")
  private Instant sourceUpdatedAt;

  @Column(name = "last_seen_at", nullable = false)
  private Instant lastSeenAt;

  protected JobListing() {}

  public JobListing(String jobId, SourceType sourceType, String boardToken, String externalId, String url, Instant sourceUpdatedAt) {
    this.id = UUID.randomUUID().toString();
    this.jobId = jobId;
    this.sourceType = sourceType;
    this.boardToken = boardToken;
    this.externalId = externalId;
    this.url = url;
    this.sourceUpdatedAt = sourceUpdatedAt;
    this.lastSeenAt = Instant.now();
  }

  public void seen(String url, Instant sourceUpdatedAt) {
    this.url = url;
    this.sourceUpdatedAt = sourceUpdatedAt;
    this.lastSeenAt = Instant.now();
  }

  public String getId() { return id; }
  public String getJobId() { return jobId; }
  public SourceType getSourceType() { return sourceType; }
  public String getBoardToken() { return boardToken; }
  public String getExternalId() { return externalId; }
  public String getUrl() { return url; }
  public Instant getSourceUpdatedAt() { return sourceUpdatedAt; }
  public Instant getLastSeenAt() { return lastSeenAt; }
}
