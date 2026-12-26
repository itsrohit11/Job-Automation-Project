package com.jobautomation.common.messaging;

import com.jobautomation.common.events.EventEnvelope;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Records an event in the outbox; call it inside the transaction that changes the state. */
public class OutboxService {

  private static final Logger log = LoggerFactory.getLogger(OutboxService.class);

  private final OutboxEventRepository repository;
  private final JsonMapper jsonMapper;
  private final String producer;

  public OutboxService(OutboxEventRepository repository, JsonMapper jsonMapper, String producer) {
    this.repository = repository;
    this.jsonMapper = jsonMapper;
    this.producer = producer;
  }

  /** @return the id of the event (the {@code eventId} of the envelope) */
  @Transactional(propagation = Propagation.MANDATORY)
  public <T> UUID enqueue(String eventType, int schemaVersion, String routingKey, String correlationId, String causationId, T payload) {
    EventEnvelope<T> envelope = EventEnvelope.of(eventType, schemaVersion, correlationId, causationId, producer, payload);
    String json = jsonMapper.writeValueAsString(envelope);
    repository.save(new OutboxEvent(envelope.eventId().toString(), eventType, routingKey, correlationId, json));
    log.atInfo()
        .addKeyValue("eventId", envelope.eventId())
        .addKeyValue("eventType", eventType)
        .addKeyValue("routingKey", routingKey)
        .log("Event queued in outbox");
    return envelope.eventId();
  }
}
