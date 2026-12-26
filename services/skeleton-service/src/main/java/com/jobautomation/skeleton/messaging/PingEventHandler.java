package com.jobautomation.skeleton.messaging;

import com.jobautomation.common.events.EventEnvelope;
import com.jobautomation.skeleton.domain.PingRecord;
import com.jobautomation.skeleton.domain.PingRecordRepository;
import com.jobautomation.skeleton.domain.ProcessedEvent;
import com.jobautomation.skeleton.domain.ProcessedEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

/**
 * Business handling of a SkeletonPinged event, in one transaction, idempotent per event id.
 * A ping created with {@code fail=true} always fails: it exercises retry and the dead-letter queue.
 */
@Service
public class PingEventHandler {

  private static final Logger log = LoggerFactory.getLogger(PingEventHandler.class);

  private final JsonMapper jsonMapper;
  private final PingRecordRepository pings;
  private final ProcessedEventRepository processed;

  public PingEventHandler(JsonMapper jsonMapper, PingRecordRepository pings, ProcessedEventRepository processed) {
    this.jsonMapper = jsonMapper;
    this.pings = pings;
    this.processed = processed;
  }

  @Transactional
  public void handle(String body) {
    EventEnvelope<SkeletonPingedPayload> event = parse(body);
    String key = SkeletonMessaging.CONSUMER + ":" + event.eventId();

    if (processed.existsById(key)) {
      log.atInfo().addKeyValue("eventId", event.eventId()).log("Duplicate event ignored (already processed)");
      return;
    }

    SkeletonPingedPayload payload = event.payload();
    if (payload.fail()) {
      // Transient-looking failure: the listener retries, then the broker dead-letters the message.
      throw new IllegalStateException("Simulated processing failure for ping " + payload.pingId());
    }

    PingRecord record =
        pings
            .findById(payload.pingId())
            .orElseThrow(() -> new IllegalStateException("Ping not found: " + payload.pingId()));
    record.markProcessed();
    pings.save(record);
    processed.save(new ProcessedEvent(key));

    log.atInfo()
        .addKeyValue("eventId", event.eventId())
        .addKeyValue("pingId", payload.pingId())
        .log("Event processed");
  }

  private EventEnvelope<SkeletonPingedPayload> parse(String body) {
    try {
      JavaType type =
          jsonMapper.getTypeFactory().constructParametricType(EventEnvelope.class, SkeletonPingedPayload.class);
      EventEnvelope<SkeletonPingedPayload> event = jsonMapper.readValue(body, type);
      if (event.eventId() == null || event.payload() == null) {
        throw new IllegalArgumentException("eventId and payload are required");
      }
      return event;
    } catch (RuntimeException ex) {
      // A message that can never be parsed will never succeed: reject it without requeue so it ends in
      // the dead-letter queue. Observed in Phase 1: the listener's retry interceptor still retries it
      // (3 attempts, ~3 s) before dead-lettering; skipping retries for such errors is future work.
      throw new AmqpRejectAndDontRequeueException("Malformed SkeletonPinged event", ex);
    }
  }
}
