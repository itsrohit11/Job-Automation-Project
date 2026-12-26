package com.jobautomation.common.messaging;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * An event waiting to be published. It is written in the SAME database transaction as the state change that
 * caused it, so a crash can never leave a change without its event or an event without its change.
 * The table is created by each service's own Flyway migration (see docs/DATABASE_DESIGN.md).
 */
@Entity
@Table(name = "outbox_event")
public class OutboxEvent {

  public enum Status {
    PENDING,
    SENT,
    /** Gave up after repeated rejections by the broker; needs a person to look at it. */
    FAILED
  }

  @Id
  @Column(length = 36, nullable = false)
  private String id;

  @Column(name = "event_type", length = 100, nullable = false)
  private String eventType;

  @Column(name = "routing_key", length = 150, nullable = false)
  private String routingKey;

  @Column(name = "correlation_id", length = 64)
  private String correlationId;

  /** The complete envelope as JSON, exactly as it will be published. */
  @Column(name = "envelope_json", nullable = false, columnDefinition = "MEDIUMTEXT")
  private String envelopeJson;

  @Enumerated(EnumType.STRING)
  @Column(length = 10, nullable = false)
  private Status status = Status.PENDING;

  @Column(nullable = false)
  private int attempts;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "sent_at")
  private Instant sentAt;

  @Column(name = "last_error", length = 500)
  private String lastError;

  protected OutboxEvent() {}

  public OutboxEvent(String id, String eventType, String routingKey, String correlationId, String envelopeJson) {
    this.id = id;
    this.eventType = eventType;
    this.routingKey = routingKey;
    this.correlationId = correlationId;
    this.envelopeJson = envelopeJson;
    this.createdAt = Instant.now();
  }

  public String getId() { return id; }
  public String getEventType() { return eventType; }
  public String getRoutingKey() { return routingKey; }
  public String getCorrelationId() { return correlationId; }
  public String getEnvelopeJson() { return envelopeJson; }
  public Status getStatus() { return status; }
  public int getAttempts() { return attempts; }
  public Instant getCreatedAt() { return createdAt; }
  public Instant getSentAt() { return sentAt; }
  public String getLastError() { return lastError; }

  public void markSent() {
    this.status = Status.SENT;
    this.sentAt = Instant.now();
    this.lastError = null;
  }

  public void recordFailure(String error, int maxAttempts) {
    this.attempts++;
    this.lastError = error == null ? null : error.substring(0, Math.min(error.length(), 500));
    if (attempts >= maxAttempts) {
      this.status = Status.FAILED;
    }
  }
}
