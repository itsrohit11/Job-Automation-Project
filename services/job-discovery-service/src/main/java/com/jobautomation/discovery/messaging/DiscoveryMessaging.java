package com.jobautomation.discovery.messaging;

import java.time.Instant;

/** Event names, routing keys and payloads of this service (contracts: docs/EVENT_CONTRACTS.md). */
public final class DiscoveryMessaging {

  public static final String CONSUMER = "job-discovery";

  public static final String REQUESTED_EVENT = "JobDiscoveryRequested";
  /** Declared in infra/rabbitmq/definitions.json. A literal because annotations need constants. */
  public static final String REQUESTED_QUEUE = "job-discovery.job-discovery-requested";

  public static final String DISCOVERED_EVENT = "JobDiscovered";
  public static final String DISCOVERED_KEY = "job.discovered";

  public static final String FINISHED_EVENT = "JobDiscoveryRunFinished";
  public static final String FINISHED_KEY = "job.discovery.finished";

  public static final int SCHEMA_VERSION = 1;

  private DiscoveryMessaging() {}

  /** Asks for a discovery run (sent by the scheduler). {@code scheduleRunId} is echoed back in the finished event. */
  public record JobDiscoveryRequested(String scheduleRunId, String trigger, String userId, Instant requestedAt) {}

  /**
   * A job that is new to the system. Downstream services fetch the full text by id when they need it.
   * {@code userId} was added to schema v1 as an optional field (consumers that do not know it ignore it).
   */
  public record JobDiscovered(String jobId, String companyName, String title, String location, String source, String externalId, String url, Instant postedAt, String fingerprint, String userId) {}

  public record JobDiscoveryRunFinished(
      String scheduleRunId,
      String discoveryRunId,
      String status,
      int companiesTotal,
      int companiesOk,
      int companiesFailed,
      int jobsFetched,
      int jobsMatched,
      int jobsNew,
      String message) {}
}
