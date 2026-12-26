package com.jobautomation.skeleton.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ping_record")
public class PingRecord {

  public static final String PENDING = "PENDING";
  public static final String PROCESSED = "PROCESSED";

  @Id
  @Column(length = 36, nullable = false)
  private String id;

  @Column(nullable = false, length = 500)
  private String message;

  @Column(nullable = false, length = 20)
  private String status;

  @Column(name = "correlation_id", nullable = false, length = 64)
  private String correlationId;

  @Column(name = "fail_requested", nullable = false)
  private boolean failRequested;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  @Version
  private long version;

  protected PingRecord() {}

  public PingRecord(String message, String correlationId, boolean failRequested) {
    this.id = UUID.randomUUID().toString();
    this.message = message;
    this.status = PENDING;
    this.correlationId = correlationId;
    this.failRequested = failRequested;
    this.createdAt = Instant.now();
    this.updatedAt = this.createdAt;
  }

  public void markProcessed() {
    this.status = PROCESSED;
    this.updatedAt = Instant.now();
  }

  public String getId() {
    return id;
  }

  public String getMessage() {
    return message;
  }

  public String getStatus() {
    return status;
  }

  public String getCorrelationId() {
    return correlationId;
  }

  public boolean isFailRequested() {
    return failRequested;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getUpdatedAt() {
    return updatedAt;
  }
}
