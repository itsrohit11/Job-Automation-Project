package com.jobautomation.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Accepts or creates the {@code X-Correlation-Id}, puts it in the logging context (MDC) for the
 * duration of the request, echoes it on the response and logs one access line per request.
 */
public class CorrelationIdFilter extends OncePerRequestFilter {

  private static final Logger log = LoggerFactory.getLogger(CorrelationIdFilter.class);

  @Override
  protected boolean shouldNotFilterAsyncDispatch() {
    return false;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String correlationId = CorrelationIds.resolve(request.getHeader(CorrelationIds.HEADER));
    MDC.put(CorrelationIds.MDC_KEY, correlationId);
    response.setHeader(CorrelationIds.HEADER, correlationId);
    long start = System.nanoTime();
    try {
      chain.doFilter(request, response);
    } finally {
      boolean actuator = request.getRequestURI().startsWith("/actuator");
      var event = actuator ? log.atDebug() : log.atInfo();
      event
          .addKeyValue("method", request.getMethod())
          .addKeyValue("path", request.getRequestURI())
          .addKeyValue("status", response.getStatus())
          .addKeyValue("durationMs", (System.nanoTime() - start) / 1_000_000)
          .log("request completed");
      MDC.remove(CorrelationIds.MDC_KEY);
    }
  }
}
