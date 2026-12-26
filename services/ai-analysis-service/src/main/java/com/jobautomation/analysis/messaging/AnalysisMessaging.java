package com.jobautomation.analysis.messaging;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Event names, routing keys and payloads of this service (contracts: docs/EVENT_CONTRACTS.md). */
public final class AnalysisMessaging {

  public static final String CONSUMER = "ai-analysis";

  /** Declared in infra/rabbitmq/definitions.json. A literal because annotations need constants. */
  public static final String DISCOVERED_QUEUE = "ai-analysis.job-discovered";

  public static final String COMPLETED_EVENT = "JobAnalysisCompleted";
  public static final String COMPLETED_KEY = "job.analysis.completed";
  public static final int SCHEMA_VERSION = 1;

  private AnalysisMessaging() {}

  /** The part of JobDiscovered this service needs; other fields are ignored. */
  @JsonIgnoreProperties(ignoreUnknown = true)
  public record JobDiscovered(String jobId, String userId, String title, String companyName, String url) {}

  /** A job was scored. Consumers (resume, approval, notification) read the details from this service by id. */
  public record JobAnalysisCompleted(String jobId, String analysisId, int score, String recommendation, String modelId, String promptVersion) {}
}
