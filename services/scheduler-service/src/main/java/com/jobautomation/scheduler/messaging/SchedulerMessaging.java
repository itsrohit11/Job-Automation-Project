package com.jobautomation.scheduler.messaging;

import java.time.Instant;

/** Events of this service (contracts: docs/EVENT_CONTRACTS.md). */
public final class SchedulerMessaging {

  public static final String CONSUMER = "scheduler";

  public static final String REQUESTED_EVENT = "JobDiscoveryRequested";
  public static final String REQUESTED_KEY = "job.discovery.requested";

  /** Declared in infra/rabbitmq/definitions.json. A literal because annotations need constants. */
  public static final String FINISHED_QUEUE = "scheduler.job-discovery-run-finished";

  public static final int SCHEMA_VERSION = 1;

  private SchedulerMessaging() {}

  public record JobDiscoveryRequested(String scheduleRunId, String trigger, String userId, Instant requestedAt) {}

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
