package com.jobautomation.skeleton.api;

import com.jobautomation.skeleton.domain.PingRecord;
import java.time.Instant;

public record PingResponse(
    String id, String message, String status, String correlationId, boolean failRequested, Instant createdAt, Instant updatedAt) {

  public static PingResponse from(PingRecord r) {
    return new PingResponse(
        r.getId(), r.getMessage(), r.getStatus(), r.getCorrelationId(), r.isFailRequested(), r.getCreatedAt(), r.getUpdatedAt());
  }
}
