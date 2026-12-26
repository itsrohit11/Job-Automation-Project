package com.jobautomation.discovery.messaging;

import com.jobautomation.common.messaging.IdempotentConsumer;
import com.jobautomation.common.events.EventTopology;
import com.jobautomation.common.web.CorrelationIds;
import com.jobautomation.discovery.application.DiscoveryService;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Entry point for JobDiscoveryRequested events from the scheduler. */
@Component
public class DiscoveryRequestedListener {

  private static final Logger log = LoggerFactory.getLogger(DiscoveryRequestedListener.class);

  private final DiscoveryService service;
  private final IdempotentConsumer idempotent;
  private final JsonMapper json;

  public DiscoveryRequestedListener(DiscoveryService service, IdempotentConsumer idempotent, JsonMapper json) {
    this.service = service;
    this.idempotent = idempotent;
    this.json = json;
  }

  @RabbitListener(queues = DiscoveryMessaging.REQUESTED_QUEUE)
  public void onMessage(Message message) {
    Object header = message.getMessageProperties().getHeader(EventTopology.HEADER_CORRELATION_ID);
    String correlationId = CorrelationIds.resolve(header != null ? header.toString() : null);
    MDC.put(CorrelationIds.MDC_KEY, correlationId);
    try {
      JsonNode envelope = json.readTree(new String(message.getBody(), StandardCharsets.UTF_8));
      UUID eventId = UUID.fromString(envelope.path("eventId").asString(""));
      var request = json.treeToValue(envelope.path("payload"), DiscoveryMessaging.JobDiscoveryRequested.class);
      if (request.userId() == null || request.userId().isBlank()) {
        throw new IllegalArgumentException("JobDiscoveryRequested has no userId");
      }
      log.atInfo().addKeyValue("eventId", eventId).addKeyValue("trigger", request.trigger()).log("Event received");
      idempotent.runOnce(DiscoveryMessaging.CONSUMER, eventId, () -> service.startFromEvent(request, correlationId));
    } finally {
      MDC.remove(CorrelationIds.MDC_KEY);
    }
  }
}
