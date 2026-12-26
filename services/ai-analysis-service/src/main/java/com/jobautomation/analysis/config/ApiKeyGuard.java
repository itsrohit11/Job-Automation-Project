package com.jobautomation.analysis.config;

import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;

/**
 * Refuses to start without a real Anthropic API key (same rule as the JWT secret). The message tells you what to
 * do and never contains the value.
 */
@Component
public class ApiKeyGuard implements InitializingBean {

  private static final Logger log = LoggerFactory.getLogger(ApiKeyGuard.class);
  static final int MIN_LENGTH = 20;

  private final AiProperties properties;

  public ApiKeyGuard(AiProperties properties) {
    this.properties = properties;
  }

  @Override
  public void afterPropertiesSet() {
    check(properties.getApiKey());
    if (properties.getMonthlyBudgetUsd() == null || properties.getMonthlyBudgetUsd().signum() <= 0) {
      throw new IllegalStateException("CLAUDE_MONTHLY_BUDGET_USD must be greater than 0 (a hard cap is required)");
    }
    log.atInfo().addKeyValue("model", properties.getModel()).addKeyValue("monthlyBudgetUsd", properties.getMonthlyBudgetUsd()).log("Anthropic API key is configured");
  }

  /** @throws IllegalStateException when the key is missing, a placeholder, or obviously not a key. */
  public static void check(String key) {
    String problem = problem(key);
    if (problem != null) {
      throw new IllegalStateException(
          "ANTHROPIC_API_KEY is " + problem + ". Put your key (from https://platform.claude.com) after ANTHROPIC_API_KEY in the .env file and start the service again. "
              + "The key is only ever read from the environment; it is not stored in the code or the database.");
    }
  }

  static String problem(String key) {
    if (key == null || key.isBlank()) return "empty";
    String k = key.strip().toLowerCase(Locale.ROOT);
    if (k.contains("change-me") || k.contains("changeme") || k.contains("your-key") || k.contains("your_key") || k.contains("placeholder") || k.contains("xxxx") || k.contains("<") || k.contains(" ")) {
      return "still a placeholder";
    }
    if (k.length() < MIN_LENGTH) return "too short to be a real key";
    return null;
  }
}
