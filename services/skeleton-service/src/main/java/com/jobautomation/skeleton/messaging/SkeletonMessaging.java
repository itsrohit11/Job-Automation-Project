package com.jobautomation.skeleton.messaging;

import com.jobautomation.common.events.EventTopology;

public final class SkeletonMessaging {

  public static final String EVENT_TYPE = "SkeletonPinged";
  public static final int SCHEMA_VERSION = 1;
  public static final String ROUTING_KEY = "skeleton.pinged";
  public static final String PRODUCER = "skeleton-service";
  public static final String CONSUMER = "skeleton";

  /**
   * Declared in infra/rabbitmq/definitions.json (with its .dlq). Must be a literal because it is used
   * in an annotation; a unit test checks it still matches {@link EventTopology#queueName}.
   */
  public static final String QUEUE = "skeleton.skeleton-pinged";

  static String conventionalQueueName() {
    return EventTopology.queueName(CONSUMER, "skeleton-pinged");
  }

  private SkeletonMessaging() {}
}
