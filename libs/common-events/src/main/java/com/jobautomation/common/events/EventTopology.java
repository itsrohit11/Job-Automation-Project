package com.jobautomation.common.events;

/**
 * Names of exchanges, queues and headers. The broker objects themselves are declared in
 * infra/rabbitmq/definitions.json; services only reference these names.
 */
public final class EventTopology {

  /** Topic exchange all domain events are published to. */
  public static final String EVENTS_EXCHANGE = "jobsearch.events";

  /** Direct exchange that receives messages that failed processing (dead letters). */
  public static final String DEAD_LETTER_EXCHANGE = "jobsearch.dlx";

  public static final String HEADER_CORRELATION_ID = "X-Correlation-Id";
  public static final String HEADER_EVENT_TYPE = "X-Event-Type";

  /** Queue naming convention: {@code <consumer>.<event-in-kebab-case>}; its DLQ adds {@code .dlq}. */
  public static String queueName(String consumer, String eventKebab) {
    return consumer + "." + eventKebab;
  }

  public static String deadLetterQueueName(String queue) {
    return queue + ".dlq";
  }

  private EventTopology() {}
}
