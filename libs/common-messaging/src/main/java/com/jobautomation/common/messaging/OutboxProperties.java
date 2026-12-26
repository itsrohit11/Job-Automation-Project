package com.jobautomation.common.messaging;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code app.outbox.*} */
@ConfigurationProperties(prefix = "app.outbox")
public class OutboxProperties {

  /** How long the relay waits for the broker to confirm one message. */
  private Duration confirmTimeout = Duration.ofSeconds(5);

  /** Rejections (not outages) after which an event is parked as FAILED. */
  private int maxAttempts = 10;

  /** How long published events are kept before cleanup. */
  private Duration keepSent = Duration.ofDays(7);

  public Duration getConfirmTimeout() { return confirmTimeout; }
  public void setConfirmTimeout(Duration confirmTimeout) { this.confirmTimeout = confirmTimeout; }
  public int getMaxAttempts() { return maxAttempts; }
  public void setMaxAttempts(int maxAttempts) { this.maxAttempts = maxAttempts; }
  public Duration getKeepSent() { return keepSent; }
  public void setKeepSent(Duration keepSent) { this.keepSent = keepSent; }
}
