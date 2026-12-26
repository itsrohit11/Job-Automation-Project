package com.jobautomation.analysis.claude;

import com.jobautomation.analysis.config.AiProperties;
import com.jobautomation.common.logging.SecretMasker;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Minimal client for the Claude Messages API ({@code POST /v1/messages}), using structured outputs
 * ({@code output_config.format = json_schema}) so the reply is a JSON object that matches {@link AnalysisSchema}.
 *
 * <p>The API key is read from {@link AiProperties} and sent only in the {@code x-api-key} header. It is never put
 * in a log line, an exception message or the database. No tools are offered to the model.
 */
@Component
public class ClaudeClient {

  private static final Logger log = LoggerFactory.getLogger(ClaudeClient.class);

  /** What came back from a successful (HTTP 200) call. */
  public record Result(String text, String stopReason, long inputTokens, long outputTokens, long durationMs) {}

  private final RestClient client;
  private final AiProperties props;
  private final JsonMapper json;

  public ClaudeClient(AiProperties props, JsonMapper json) {
    this.props = props;
    this.json = json;
    HttpClient http = HttpClient.newBuilder().connectTimeout(props.getConnectTimeout()).build();
    JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
    factory.setReadTimeout(props.getReadTimeout());
    this.client = RestClient.builder().baseUrl(props.getBaseUrl()).requestFactory(factory).build();
  }

  public Result complete(String system, String user, JsonNode schema) {
    Map<String, Object> body =
        Map.of(
            "model", props.getModel(),
            "max_tokens", props.getMaxOutputTokens(),
            "system", system,
            "messages", List.of(Map.of("role", "user", "content", user)),
            "output_config", Map.of("format", Map.of("type", "json_schema", "schema", schema)));
    long started = System.nanoTime();
    try {
      return client
          .post()
          .uri("/v1/messages")
          .header("x-api-key", props.getApiKey())
          .header("anthropic-version", props.getApiVersion())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON)
          .body(body)
          .exchange(
              (request, response) -> {
                int status = response.getStatusCode().value();
                String raw = new String(response.getBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                long ms = (System.nanoTime() - started) / 1_000_000;
                if (status == 200) {
                  return parseSuccess(raw, ms);
                }
                throw failure(status, raw, response.getHeaders());
              },
              true);
    } catch (ClaudeException e) {
      throw e;
    } catch (RestClientException e) {
      // Do not include e.getMessage(): it can echo the URL; the class name is enough to diagnose.
      throw new ClaudeException(ClaudeException.Kind.NETWORK, 0, "Could not reach the Claude API (" + e.getClass().getSimpleName() + ")", null, e);
    }
  }

  Result parseSuccess(String raw, long durationMs) {
    JsonNode root = json.readTree(raw);
    StringBuilder text = new StringBuilder();
    for (JsonNode block : root.path("content")) {
      if ("text".equals(block.path("type").asString(""))) {
        text.append(block.path("text").asString(""));
      }
    }
    JsonNode usage = root.path("usage");
    return new Result(text.toString(), root.path("stop_reason").asString(""), usage.path("input_tokens").asLong(0), usage.path("output_tokens").asLong(0), durationMs);
  }

  ClaudeException failure(int status, String raw, HttpHeaders headers) {
    String type = "";
    String message = "";
    try {
      JsonNode err = json.readTree(raw).path("error");
      type = err.path("type").asString("");
      message = err.path("message").asString("");
    } catch (RuntimeException ignored) {
      // body was not JSON (for example a proxy error page); only the status is used
    }
    Duration retryAfter = parseRetryAfter(headers.getFirst("retry-after"));
    ClaudeException.Kind kind;
    if (status == 401 || status == 403) {
      kind = ClaudeException.Kind.AUTH;
    } else if (status == 429) {
      kind = ClaudeException.Kind.RATE_LIMIT;
    } else if (status == 529) {
      kind = ClaudeException.Kind.OVERLOADED;
    } else if (status >= 500) {
      kind = ClaudeException.Kind.SERVER;
    } else if (message.toLowerCase(Locale.ROOT).contains("credit balance")) {
      kind = ClaudeException.Kind.BILLING;
    } else {
      kind = ClaudeException.Kind.BAD_REQUEST;
    }
    String safe = SecretMasker.mask(message);
    if (safe.length() > 200) safe = safe.substring(0, 200);
    String text = "Claude API answered " + status + (type.isEmpty() ? "" : " " + type) + (safe.isEmpty() ? "" : ": " + safe);
    log.atWarn().addKeyValue("status", status).addKeyValue("errorType", type).log("Claude API call failed");
    return new ClaudeException(kind, status, text, retryAfter, null);
  }

  static Duration parseRetryAfter(String header) {
    if (header == null || header.isBlank()) return null;
    try {
      long seconds = Long.parseLong(header.strip());
      return Duration.ofSeconds(Math.min(Math.max(seconds, 1), 3600));
    } catch (NumberFormatException e) {
      return null;
    }
  }
}
