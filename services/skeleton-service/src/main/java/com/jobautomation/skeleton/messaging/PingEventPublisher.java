package com.jobautomation.skeleton.messaging;

import com.jobautomation.common.events.EventEnvelope;
import com.jobautomation.common.events.EventTopology;
import com.jobautomation.skeleton.domain.PingRecord;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Publishes SkeletonPinged events to the shared topic exchange. */
@Component
public class PingEventPublisher {

  private static final Logger log = LoggerFactory.getLogger(PingEventPublisher.class);

  private final RabbitTemplate rabbitTemplate;
  private final JsonMapper jsonMapper;

  public PingEventPublisher(RabbitTemplate rabbitTemplate, JsonMapper jsonMapper) {
    this.rabbitTemplate = rabbitTemplate;
    this.jsonMapper = jsonMapper;
  }

  /** The broker hands back messages it could not route to any queue; make that loud, not silent. */
  @PostConstruct
  void registerReturnsCallback() {
    rabbitTemplate.setReturnsCallback(
        returned -> {
          // The broker hands headers back as its own string type, so read as Object and convert.
          Object header =
              returned.getMessage().getMessageProperties().getHeader(EventTopology.HEADER_CORRELATION_ID);
          log.atError()
              .addKeyValue("exchange", returned.getExchange())
              .addKeyValue("routingKey", returned.getRoutingKey())
              .addKeyValue("replyCode", returned.getReplyCode())
              .addKeyValue("correlationId", header != null ? header.toString() : "unknown")
              .log("Event could not be routed to any queue and was returned by the broker");
        });
  }

  public void publish(PingRecord record) {
    var payload = new SkeletonPingedPayload(record.getId(), record.getMessage(), record.isFailRequested());
    var envelope =
        EventEnvelope.of(
            SkeletonMessaging.EVENT_TYPE,
            SkeletonMessaging.SCHEMA_VERSION,
            record.getCorrelationId(),
            null,
            SkeletonMessaging.PRODUCER,
            payload);
    String json = jsonMapper.writeValueAsString(envelope);

    rabbitTemplate.convertAndSend(
        EventTopology.EVENTS_EXCHANGE,
        SkeletonMessaging.ROUTING_KEY,
        json,
        message -> {
          message.getMessageProperties().setHeader(EventTopology.HEADER_CORRELATION_ID, record.getCorrelationId());
          message.getMessageProperties().setHeader(EventTopology.HEADER_EVENT_TYPE, SkeletonMessaging.EVENT_TYPE);
          return message;
        });

    log.atInfo()
        .addKeyValue("eventId", envelope.eventId())
        .addKeyValue("eventType", SkeletonMessaging.EVENT_TYPE)
        .addKeyValue("routingKey", SkeletonMessaging.ROUTING_KEY)
        .addKeyValue("pingId", record.getId())
        .log("Event published");
  }
}
