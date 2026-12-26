package com.jobautomation.skeleton.messaging;

import com.jobautomation.common.events.EventTopology;
import com.jobautomation.common.web.CorrelationIds;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/** Entry point for SkeletonPinged messages: restores the correlation id, then delegates. */
@Component
public class PingEventListener {

  private static final Logger log = LoggerFactory.getLogger(PingEventListener.class);

  private final PingEventHandler handler;

  public PingEventListener(PingEventHandler handler) {
    this.handler = handler;
  }

  @RabbitListener(queues = SkeletonMessaging.QUEUE)
  public void onMessage(Message message) {
    Object header = message.getMessageProperties().getHeader(EventTopology.HEADER_CORRELATION_ID);
    MDC.put(CorrelationIds.MDC_KEY, CorrelationIds.resolve(header != null ? header.toString() : null));
    try {
      log.atInfo()
          .addKeyValue("queue", SkeletonMessaging.QUEUE)
          .addKeyValue("redelivered", message.getMessageProperties().isRedelivered())
          .log("Event received");
      handler.handle(new String(message.getBody(), StandardCharsets.UTF_8));
    } finally {
      MDC.remove(CorrelationIds.MDC_KEY);
    }
  }
}
