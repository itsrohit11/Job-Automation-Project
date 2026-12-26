package com.jobautomation.analysis.messaging;

import com.jobautomation.analysis.application.AnalysisService;
import com.jobautomation.common.events.EventTopology;
import com.jobautomation.common.messaging.IdempotentConsumer;
import com.jobautomation.common.web.CorrelationIds;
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

/** Queues an analysis for every JobDiscovered event. The model is called later, by the worker, never here. */
@Component
public class JobDiscoveredListener {

  private static final Logger log = LoggerFactory.getLogger(JobDiscoveredListener.class);

  private final AnalysisService service;
  private final IdempotentConsumer idempotent;
  private final JsonMapper json;

  public JobDiscoveredListener(AnalysisService service, IdempotentConsumer idempotent, JsonMapper json) {
    this.service = service;
    this.idempotent = idempotent;
    this.json = json;
  }

  @RabbitListener(queues = AnalysisMessaging.DISCOVERED_QUEUE)
  public void onMessage(Message message) {
    Object header = message.getMessageProperties().getHeader(EventTopology.HEADER_CORRELATION_ID);
    String correlationId = CorrelationIds.resolve(header != null ? header.toString() : null);
    MDC.put(CorrelationIds.MDC_KEY, correlationId);
    try {
      JsonNode envelope = json.readTree(new String(message.getBody(), StandardCharsets.UTF_8));
      UUID eventId = UUID.fromString(envelope.path("eventId").asString(""));
      var job = json.treeToValue(envelope.path("payload"), AnalysisMessaging.JobDiscovered.class);
      if (job.jobId() == null || job.jobId().isBlank() || job.userId() == null || job.userId().isBlank()) {
        throw new IllegalArgumentException("JobDiscovered has no jobId / userId");
      }
      log.atInfo().addKeyValue("eventId", eventId).addKeyValue("jobId", job.jobId()).log("Event received");
      idempotent.runOnce(AnalysisMessaging.CONSUMER, eventId, () -> service.enqueue(job));
    } finally {
      MDC.remove(CorrelationIds.MDC_KEY);
    }
  }
}
