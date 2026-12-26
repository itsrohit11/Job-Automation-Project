package com.jobautomation.analysis.claude;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jobautomation.analysis.config.AiProperties;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Talks to a local fake of the Messages API; no real network, no real key. */
class ClaudeClientTest {

  static final String KEY = "sk-ant-api03-FAKE-key-for-tests-only-0000";

  private final JsonMapper json = JsonMapper.builder().build();
  private HttpServer server;
  private final AtomicReference<String> lastBody = new AtomicReference<>();
  private final AtomicReference<com.sun.net.httpserver.Headers> lastHeaders = new AtomicReference<>();
  private volatile int status = 200;
  private volatile String reply = "";
  private volatile String retryAfter;

  @BeforeEach
  void start() throws Exception {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/v1/messages",
        ex -> {
          lastBody.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
          lastHeaders.set(ex.getRequestHeaders());
          byte[] out = reply.getBytes(StandardCharsets.UTF_8);
          ex.getResponseHeaders().add("Content-Type", "application/json");
          if (retryAfter != null) ex.getResponseHeaders().add("retry-after", retryAfter);
          ex.sendResponseHeaders(status, out.length);
          ex.getResponseBody().write(out);
          ex.close();
        });
    server.start();
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  private ClaudeClient client() {
    AiProperties p = new AiProperties();
    p.setApiKey(KEY);
    p.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
    p.setReadTimeout(Duration.ofSeconds(5));
    return new ClaudeClient(p, json);
  }

  private JsonNode schema() {
    return AnalysisSchema.schema(json);
  }

  @Test
  void sendsTheKeyVersionAndStructuredOutputRequest() {
    reply = "{\"content\":[{\"type\":\"text\",\"text\":\"{\\\"a\\\":1}\"}],\"stop_reason\":\"end_turn\",\"usage\":{\"input_tokens\":1234,\"output_tokens\":321}}";
    var result = client().complete("SYS", "USER", schema());
    assertThat(result.text()).isEqualTo("{\"a\":1}");
    assertThat(result.stopReason()).isEqualTo("end_turn");
    assertThat(result.inputTokens()).isEqualTo(1234);
    assertThat(result.outputTokens()).isEqualTo(321);

    assertThat(lastHeaders.get().getFirst("x-api-key")).isEqualTo(KEY);
    assertThat(lastHeaders.get().getFirst("anthropic-version")).isEqualTo("2023-06-01");
    JsonNode body = json.readTree(lastBody.get());
    assertThat(body.path("model").asString()).isEqualTo("claude-haiku-5-5");
    assertThat(body.path("system").asString()).isEqualTo("SYS");
    assertThat(body.path("messages").get(0).path("content").asString()).isEqualTo("USER");
    assertThat(body.path("output_config").path("format").path("type").asString()).isEqualTo("json_schema");
    assertThat(body.path("output_config").path("format").path("schema").path("additionalProperties").asBoolean(true)).isFalse();
    assertThat(body.has("tools")).isFalse();
    assertThat(body.has("tool_choice")).isFalse();
    assertThat(lastBody.get()).doesNotContain(KEY);
  }

  @Test
  void classifiesErrorsAndNeverLeaksTheKey() {
    status = 401;
    reply = "{\"type\":\"error\",\"error\":{\"type\":\"authentication_error\",\"message\":\"invalid x-api-key " + KEY + "\"},\"request_id\":\"r1\"}";
    assertThatThrownBy(() -> client().complete("s", "u", schema()))
        .isInstanceOfSatisfying(
            ClaudeException.class,
            e -> {
              assertThat(e.kind()).isEqualTo(ClaudeException.Kind.AUTH);
              assertThat(e.kind().retryable()).isFalse();
              assertThat(e.getMessage()).doesNotContain(KEY).contains("401");
            });

    status = 429;
    retryAfter = "17";
    reply = "{\"type\":\"error\",\"error\":{\"type\":\"rate_limit_error\",\"message\":\"slow down\"}}";
    assertThatThrownBy(() -> client().complete("s", "u", schema()))
        .isInstanceOfSatisfying(
            ClaudeException.class,
            e -> {
              assertThat(e.kind()).isEqualTo(ClaudeException.Kind.RATE_LIMIT);
              assertThat(e.retryAfter()).isEqualTo(Duration.ofSeconds(17));
              assertThat(e.kind().retryable()).isTrue();
            });

    retryAfter = null;
    status = 529;
    assertThatThrownBy(() -> client().complete("s", "u", schema())).isInstanceOfSatisfying(ClaudeException.class, e -> assertThat(e.kind()).isEqualTo(ClaudeException.Kind.OVERLOADED));
    status = 500;
    reply = "<html>bad gateway</html>";
    assertThatThrownBy(() -> client().complete("s", "u", schema())).isInstanceOfSatisfying(ClaudeException.class, e -> assertThat(e.kind()).isEqualTo(ClaudeException.Kind.SERVER));
    status = 413;
    reply = "{\"type\":\"error\",\"error\":{\"type\":\"request_too_large\",\"message\":\"too big\"}}";
    assertThatThrownBy(() -> client().complete("s", "u", schema())).isInstanceOfSatisfying(ClaudeException.class, e -> assertThat(e.kind()).isEqualTo(ClaudeException.Kind.BAD_REQUEST));
    status = 400;
    reply = "{\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\",\"message\":\"Your credit balance is too low to access the API\"}}";
    assertThatThrownBy(() -> client().complete("s", "u", schema())).isInstanceOfSatisfying(ClaudeException.class, e -> assertThat(e.kind()).isEqualTo(ClaudeException.Kind.BILLING));
  }

  @Test
  void anUnreachableServerIsARetryableNetworkError() {
    AiProperties p = new AiProperties();
    p.setApiKey(KEY);
    p.setBaseUrl("http://127.0.0.1:1");
    p.setConnectTimeout(Duration.ofSeconds(1));
    assertThatThrownBy(() -> new ClaudeClient(p, json).complete("s", "u", schema()))
        .isInstanceOfSatisfying(
            ClaudeException.class,
            e -> {
              assertThat(e.kind()).isEqualTo(ClaudeException.Kind.NETWORK);
              assertThat(e.getMessage()).doesNotContain(KEY);
            });
  }

  @Test
  void theSchemaIsStrict() {
    JsonNode s = schema();
    assertThat(s.path("additionalProperties").asBoolean(true)).isFalse();
    assertThat(s.path("required")).hasSize(9);
    assertThat(s.path("properties").path("years_required").path("type").asString()).isEqualTo("integer");
  }
}
