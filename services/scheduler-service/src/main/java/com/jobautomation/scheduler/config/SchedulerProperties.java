package com.jobautomation.scheduler.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code app.scheduler.*} */
@ConfigurationProperties(prefix = "app.scheduler")
public class SchedulerProperties {

  /** How often the schedule is checked. */
  private Duration tickInterval = Duration.ofSeconds(30);

  /** A request that has not been answered after this long is marked TIMED_OUT and stops blocking new runs. */
  private Duration responseTimeout = Duration.ofMinutes(45);

  /** A slot that is at most this late counts as SCHEDULED; later ones are CATCHUP runs. */
  private Duration onTimeWindow = Duration.ofMinutes(5);

  public Duration getTickInterval() { return tickInterval; }
  public void setTickInterval(Duration tickInterval) { this.tickInterval = tickInterval; }
  public Duration getResponseTimeout() { return responseTimeout; }
  public void setResponseTimeout(Duration responseTimeout) { this.responseTimeout = responseTimeout; }
  public Duration getOnTimeWindow() { return onTimeWindow; }
  public void setOnTimeWindow(Duration onTimeWindow) { this.onTimeWindow = onTimeWindow; }
}
