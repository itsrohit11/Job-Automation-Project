package com.jobautomation.analysis.config;

import java.math.BigDecimal;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings of the AI analysis. The API key comes only from the environment ({@code ANTHROPIC_API_KEY} in
 * {@code .env}); it has no default and is never logged.
 */
@ConfigurationProperties("app.ai")
public class AiProperties {

  /** Secret. Empty until you fill it in; the service refuses to start without a real value. */
  private String apiKey = "";

  private String baseUrl = "https://api.anthropic.com";

  /** Value of the {@code anthropic-version} header. Configurable because Anthropic may publish newer versions. */
  private String apiVersion = "2023-06-01";

  /** Model id. Haiku is the cheap default; change it here if you want a stronger model (see prices below). */
  private String model = "claude-haiku-5-5";

  /** Price in US dollars per million tokens, used to compute the cost of every call. Keep in step with the price list. */
  private BigDecimal inputUsdPerMTok = new BigDecimal("0.10");

  private BigDecimal outputUsdPerMTok = new BigDecimal("0.50");

  /** Hard monthly spending cap (UTC calendar month). When reached no further call is made. */
  private BigDecimal monthlyBudgetUsd = new BigDecimal("10");

  private int maxOutputTokens = 1800;
  private int maxDescriptionChars = 12000;
  private int maxFieldChars = 400;
  private Duration connectTimeout = Duration.ofSeconds(5);
  private Duration readTimeout = Duration.ofSeconds(90);

  /** Increase when the prompt or the scoring rules change; stored with every result. */
  private String promptVersion = "v1";

  private boolean workerEnabled = true;
  private Duration pollInterval = Duration.ofSeconds(5);
  private int maxAttempts = 5;
  private Duration retryBackoff = Duration.ofMinutes(2);
  /** After a 401/403 the worker stops calling the API for this long (the key is wrong; retrying burns nothing but time). */
  private Duration authPause = Duration.ofMinutes(30);

  private int strongMatchScore = 75;
  private int considerScore = 55;

  private String userProfileBaseUrl = "http://localhost:8081";
  private String jobDiscoveryBaseUrl = "http://localhost:8082";

  public String getApiKey() { return apiKey; }
  public void setApiKey(String apiKey) { this.apiKey = apiKey; }
  public String getBaseUrl() { return baseUrl; }
  public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
  public String getApiVersion() { return apiVersion; }
  public void setApiVersion(String apiVersion) { this.apiVersion = apiVersion; }
  public String getModel() { return model; }
  public void setModel(String model) { this.model = model; }
  public BigDecimal getInputUsdPerMTok() { return inputUsdPerMTok; }
  public void setInputUsdPerMTok(BigDecimal v) { this.inputUsdPerMTok = v; }
  public BigDecimal getOutputUsdPerMTok() { return outputUsdPerMTok; }
  public void setOutputUsdPerMTok(BigDecimal v) { this.outputUsdPerMTok = v; }
  public BigDecimal getMonthlyBudgetUsd() { return monthlyBudgetUsd; }
  public void setMonthlyBudgetUsd(BigDecimal v) { this.monthlyBudgetUsd = v; }
  public int getMaxOutputTokens() { return maxOutputTokens; }
  public void setMaxOutputTokens(int v) { this.maxOutputTokens = v; }
  public int getMaxDescriptionChars() { return maxDescriptionChars; }
  public void setMaxDescriptionChars(int v) { this.maxDescriptionChars = v; }
  public int getMaxFieldChars() { return maxFieldChars; }
  public void setMaxFieldChars(int v) { this.maxFieldChars = v; }
  public Duration getConnectTimeout() { return connectTimeout; }
  public void setConnectTimeout(Duration v) { this.connectTimeout = v; }
  public Duration getReadTimeout() { return readTimeout; }
  public void setReadTimeout(Duration v) { this.readTimeout = v; }
  public String getPromptVersion() { return promptVersion; }
  public void setPromptVersion(String v) { this.promptVersion = v; }
  public boolean isWorkerEnabled() { return workerEnabled; }
  public void setWorkerEnabled(boolean v) { this.workerEnabled = v; }
  public Duration getPollInterval() { return pollInterval; }
  public void setPollInterval(Duration v) { this.pollInterval = v; }
  public int getMaxAttempts() { return maxAttempts; }
  public void setMaxAttempts(int v) { this.maxAttempts = v; }
  public Duration getRetryBackoff() { return retryBackoff; }
  public void setRetryBackoff(Duration v) { this.retryBackoff = v; }
  public Duration getAuthPause() { return authPause; }
  public void setAuthPause(Duration v) { this.authPause = v; }
  public int getStrongMatchScore() { return strongMatchScore; }
  public void setStrongMatchScore(int v) { this.strongMatchScore = v; }
  public int getConsiderScore() { return considerScore; }
  public void setConsiderScore(int v) { this.considerScore = v; }
  public String getUserProfileBaseUrl() { return userProfileBaseUrl; }
  public void setUserProfileBaseUrl(String v) { this.userProfileBaseUrl = v; }
  public String getJobDiscoveryBaseUrl() { return jobDiscoveryBaseUrl; }
  public void setJobDiscoveryBaseUrl(String v) { this.jobDiscoveryBaseUrl = v; }

  /** Never prints the key. */
  @Override
  public String toString() {
    return "AiProperties[model=" + model + ", budget=" + monthlyBudgetUsd + ", apiKey=" + (apiKey == null || apiKey.isBlank() ? "<empty>" : "****") + "]";
  }
}
