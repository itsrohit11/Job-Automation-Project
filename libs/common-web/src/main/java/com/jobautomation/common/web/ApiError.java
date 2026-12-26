package com.jobautomation.common.web;

import java.time.Instant;
import java.util.List;

/** Standard error body returned by every service (see docs/API_DOCUMENTATION.md). */
public record ApiError(
    Instant timestamp,
    int status,
    String error,
    String code,
    String message,
    String path,
    String correlationId,
    List<String> details) {}
