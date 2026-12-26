package com.jobautomation.common.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Envelope wrapped around every event (docs/EVENT_CONTRACTS.md). Breaking payload changes bump
 * {@code schemaVersion}; additive changes keep it.
 */
public record EventEnvelope<T>(
    UUID eventId,
    String eventType,
    int schemaVersion,
    Instant occurredAt,
    String correlationId,
    String causationId,
    String producer,
    T payload) {

  public static <T> EventEnvelope<T> of(
      String eventType,
      int schemaVersion,
      String correlationId,
      String causationId,
      String producer,
      T payload) {
    return new EventEnvelope<>(
        UUID.randomUUID(), eventType, schemaVersion, Instant.now(), correlationId, causationId, producer, payload);
  }
}
