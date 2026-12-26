package com.jobautomation.discovery.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code app.discovery.*} */
@ConfigurationProperties(prefix = "app.discovery")
public class DiscoveryProperties {

  /** Pause between two detail requests to the same board (be polite to the job-board servers). */
  private Duration detailDelay = Duration.ofMillis(250);

  /** At most this many descriptions are fetched per company per run; the rest follow in the next run. */
  private int maxDetailsPerCompany = 150;

  /** A run stuck longer than this is no longer treated as "in progress". */
  private Duration staleRunAfter = Duration.ofMinutes(45);

  public Duration getDetailDelay() { return detailDelay; }
  public void setDetailDelay(Duration detailDelay) { this.detailDelay = detailDelay; }
  public int getMaxDetailsPerCompany() { return maxDetailsPerCompany; }
  public void setMaxDetailsPerCompany(int maxDetailsPerCompany) { this.maxDetailsPerCompany = maxDetailsPerCompany; }
  public Duration getStaleRunAfter() { return staleRunAfter; }
  public void setStaleRunAfter(Duration staleRunAfter) { this.staleRunAfter = staleRunAfter; }
}
