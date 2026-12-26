package com.jobautomation.common.messaging;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.annotation.Transactional;

/**
 * Runs the side effect of an event at most once per consumer: the "processed" marker is written in the same
 * transaction as the side effect, so either both happen or neither does.
 */
public class IdempotentConsumer {

  private static final Logger log = LoggerFactory.getLogger(IdempotentConsumer.class);

  private final ProcessedEventRepository repository;

  public IdempotentConsumer(ProcessedEventRepository repository) {
    this.repository = repository;
  }

  /** @return true when the work ran, false when this event was already handled */
  @Transactional
  public boolean runOnce(String consumer, UUID eventId, Runnable work) {
    String key = consumer + ":" + eventId;
    if (repository.existsById(key)) {
      log.atInfo().addKeyValue("eventId", eventId).addKeyValue("consumer", consumer).log("Duplicate event ignored (already processed)");
      return false;
    }
    repository.save(new ProcessedEvent(key));
    work.run();
    return true;
  }
}
