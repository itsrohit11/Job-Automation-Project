package com.jobautomation.gateway;

import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * First filter of the gateway, running before Spring Security so that even rejected requests (401)
 * carry a correlation id: keeps a valid incoming {@code X-Correlation-Id}, otherwise creates one,
 * forwards it downstream, echoes it on the response and writes one access-log line per request.
 */
@Component
public class CorrelationIdWebFilter implements WebFilter, Ordered {

  public static final String HEADER = "X-Correlation-Id";
  private static final Pattern VALID = Pattern.compile("^[A-Za-z0-9-]{8,64}$");
  private static final Logger log = LoggerFactory.getLogger(CorrelationIdWebFilter.class);

  @Override
  public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
    String incoming = exchange.getRequest().getHeaders().getFirst(HEADER);
    String correlationId =
        incoming != null && VALID.matcher(incoming).matches() ? incoming : UUID.randomUUID().toString();

    ServerHttpRequest request = exchange.getRequest().mutate().header(HEADER, correlationId).build();
    exchange.getResponse().getHeaders().set(HEADER, correlationId);
    long start = System.nanoTime();

    return chain
        .filter(exchange.mutate().request(request).build())
        .doFinally(
            signal -> {
              String path = exchange.getRequest().getURI().getPath();
              var status = exchange.getResponse().getStatusCode();
              var event = path.startsWith("/actuator") ? log.atDebug() : log.atInfo();
              event
                  .addKeyValue("correlationId", correlationId)
                  .addKeyValue("method", exchange.getRequest().getMethod().name())
                  .addKeyValue("path", path)
                  .addKeyValue("status", status != null ? status.value() : 0)
                  .addKeyValue("durationMs", (System.nanoTime() - start) / 1_000_000)
                  .log("gateway request completed");
            });
  }

  @Override
  public int getOrder() {
    return Ordered.HIGHEST_PRECEDENCE;
  }
}
