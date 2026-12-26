package com.jobautomation.scheduler.messaging;

import com.jobautomation.common.events.EventTopology;
import com.jobautomation.common.messaging.IdempotentConsumer;
import com.jobautomation.common.web.CorrelationIds;
import com.jobautomation.scheduler.application.ScheduleService;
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

/** Entry point for JobDiscoveryRunFinished events: records the outcome in the run history. */
@Component
public class FinishedListener {

  private static final Logger log = LoggerFactory.getLogger(FinishedListener.class);

  private final ScheduleService service;
  private final IdempotentConsumer idempotent;
  private final JsonMapper json;

  public FinishedListener(ScheduleService service, IdempotentConsumer idempotent, JsonMapper json) {
    this.service = service;
    this.idempotent = idempotent;
    this.json = json;
  }

  @RabbitListener(queues = SchedulerMessaging.FINISHED_QUEUE)
  public void onMessage(Message message) {
    Object header = message.getMessageProperties().getHeader(EventTopology.HEADER_CORRELATION_ID);
    MDC.put(CorrelationIds.MDC_KEY, CorrelationIds.resolve(header != null ? header.toString() : null));
    try {
      JsonNode envelope = json.readTree(new String(message.getBody(), StandardCharsets.UTF_8));
      UUID eventId = UUID.fromString(envelope.path("eventId").asString(""));
      var event = json.treeToValue(envelope.path("payload"), SchedulerMessaging.JobDiscoveryRunFinished.class);
      log.atInfo().addKeyValue("eventId", eventId).addKeyValue("status", event.status()).log("Event received");
      idempotent.runOnce(SchedulerMessaging.CONSUMER, eventId, () -> {
        if (!service.onDiscoveryFinished(event)) {
          log.atInfo().addKeyValue("discoveryRunId", event.discoveryRunId()).log("Run finished event is not for a scheduled run; ignored");
        }
      });
    } finally {
      MDC.remove(CorrelationIds.MDC_KEY);
    }
  }
}
