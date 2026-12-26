package com.jobautomation.common.messaging;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Marks an event as handled by a consumer so a redelivery has no second effect. Key: {@code <consumer>:<eventId>}. */
@Entity
@Table(name = "processed_event")
public class ProcessedEvent {

  @Id
  @Column(length = 160, nullable = false)
  private String id;

  @Column(name = "processed_at", nullable = false)
  private Instant processedAt;

  protected ProcessedEvent() {}

  public ProcessedEvent(String id) {
    this.id = id;
    this.processedAt = Instant.now();
  }

  public String getId() { return id; }
  public Instant getProcessedAt() { return processedAt; }
}
