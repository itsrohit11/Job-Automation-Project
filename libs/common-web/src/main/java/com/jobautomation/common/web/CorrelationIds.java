package com.jobautomation.common.web;

import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;

/** Helpers for the correlation id that ties one workflow together across all services. */
public final class CorrelationIds {

  public static final String HEADER = "X-Correlation-Id";
  public static final String MDC_KEY = "correlationId";

  private static final Pattern VALID = Pattern.compile("^[A-Za-z0-9-]{8,64}$");

  private CorrelationIds() {}

  /** Returns the incoming id when it is well formed, otherwise a fresh UUID. */
  public static String resolve(String incoming) {
    return incoming != null && VALID.matcher(incoming).matches() ? incoming : newId();
  }

  public static String newId() {
    return UUID.randomUUID().toString();
  }

  /** The correlation id of the current thread, or null when none is set. */
  public static String current() {
    return MDC.get(MDC_KEY);
  }
}
