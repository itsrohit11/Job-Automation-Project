package com.jobautomation.common.messaging;

import com.jobautomation.common.events.EventTopology;
import com.jobautomation.common.web.CorrelationIds;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Publishes pending outbox events to RabbitMQ and marks them sent once the broker has confirmed them.
 * Delivery is at least once: if the service stops between the confirm and the database update, the event is
 * sent again, which is why every consumer is idempotent (see IdempotentConsumer).
 *
 * <p>One relay per service instance; this app runs a single instance of each service.
 */
public class OutboxRelay {

  private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

  private final OutboxEventRepository repository;
  private final RabbitTemplate rabbitTemplate;
  private final TransactionTemplate tx;
  private final OutboxProperties properties;
  private Instant lastBrokerWarning = Instant.EPOCH;

  public OutboxRelay(OutboxEventRepository repository, RabbitTemplate rabbitTemplate, TransactionTemplate tx, OutboxProperties properties) {
    this.repository = repository;
    this.rabbitTemplate = rabbitTemplate;
    this.tx = tx;
    this.properties = properties;
    // An unroutable message comes back from the broker: make it loud (the confirm alone would say "ok").
    rabbitTemplate.setReturnsCallback(
        returned -> {
          Object header = returned.getMessage().getMessageProperties().getHeader(EventTopology.HEADER_CORRELATION_ID);
          log.atError()
              .addKeyValue("exchange", returned.getExchange())
              .addKeyValue("routingKey", returned.getRoutingKey())
              .addKeyValue("replyCode", returned.getReplyCode())
              .addKeyValue("correlationId", header != null ? header.toString() : "unknown")
              .log("Event could not be routed to any queue and was returned by the broker");
        });
  }

  @Scheduled(fixedDelayString = "${app.outbox.relay-interval:2s}")
  public void relay() {
    List<OutboxEvent> batch = repository.findTop50ByStatusOrderByCreatedAtAsc(OutboxEvent.Status.PENDING);
    for (OutboxEvent event : batch) {
      if (!publish(event)) {
        return; // broker trouble: stop this round, try again at the next tick
      }
    }
  }

  /** Housekeeping once an hour: forget events that were sent long ago. */
  @Scheduled(fixedDelay = 3_600_000, initialDelay = 600_000)
  public void cleanup() {
    Instant cutoff = Instant.now().minus(properties.getKeepSent());
    Integer removed = tx.execute(status -> repository.deleteSentBefore(cutoff));
    if (removed != null && removed > 0) {
      log.atInfo().addKeyValue("removed", removed).log("Old sent outbox events removed");
    }
  }

  /** @return false when the broker could not be reached (the caller stops the round) */
  boolean publish(OutboxEvent event) {
    MDC.put(CorrelationIds.MDC_KEY, event.getCorrelationId() != null ? event.getCorrelationId() : CorrelationIds.newId());
    try {
      CorrelationData data = new CorrelationData(event.getId());
      rabbitTemplate.convertAndSend(
          EventTopology.EVENTS_EXCHANGE,
          event.getRoutingKey(),
          event.getEnvelopeJson(),
          message -> {
            message.getMessageProperties().setMessageId(event.getId());
            if (event.getCorrelationId() != null) {
              message.getMessageProperties().setHeader(EventTopology.HEADER_CORRELATION_ID, event.getCorrelationId());
            }
            message.getMessageProperties().setHeader(EventTopology.HEADER_EVENT_TYPE, event.getEventType());
            return message;
          },
          data);
      CorrelationData.Confirm confirm = data.getFuture().get(properties.getConfirmTimeout().toMillis(), TimeUnit.MILLISECONDS);
      if (confirm.ack() && data.getReturned() == null) {
        tx.executeWithoutResult(s -> repository.findById(event.getId()).ifPresent(e -> {
          e.markSent();
          repository.save(e);
        }));
        log.atInfo()
            .addKeyValue("eventId", event.getId())
            .addKeyValue("eventType", event.getEventType())
            .addKeyValue("routingKey", event.getRoutingKey())
            .log("Event published");
        return true;
      }
      String reason = data.getReturned() != null ? "unroutable: no queue is bound to " + event.getRoutingKey() : "broker rejected the message: " + confirm.reason();
      recordFailure(event, reason);
      return true; // the event's own problem, not the broker's: continue with the next one
    } catch (AmqpException | java.util.concurrent.TimeoutException e) {
      warnBrokerProblem(e);
      return false;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return false;
    } catch (java.util.concurrent.ExecutionException e) {
      warnBrokerProblem(e);
      return false;
    } finally {
      MDC.remove(CorrelationIds.MDC_KEY);
    }
  }

  private void recordFailure(OutboxEvent event, String reason) {
    tx.executeWithoutResult(s -> repository.findById(event.getId()).ifPresent(e -> {
      e.recordFailure(reason, properties.getMaxAttempts());
      repository.save(e);
    }));
    log.atWarn()
        .addKeyValue("eventId", event.getId())
        .addKeyValue("eventType", event.getEventType())
        .addKeyValue("reason", reason)
        .log("Event could not be published");
  }

  /** Broker down is not the event's fault: do not burn its attempts, and warn at most once a minute. */
  private void warnBrokerProblem(Exception e) {
    Instant now = Instant.now();
    if (Duration.between(lastBrokerWarning, now).compareTo(Duration.ofMinutes(1)) >= 0) {
      lastBrokerWarning = now;
      log.atWarn().addKeyValue("error", e.getClass().getSimpleName()).log("Broker not reachable; pending events will be sent when it is back");
    }
  }
}
