package com.jobautomation.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;

class CommonWebTest {

  @Test
  void filterKeepsAValidIncomingCorrelationIdAndEchoesIt() throws Exception {
    var request = new MockHttpServletRequest("GET", "/api/v1/x");
    request.addHeader(CorrelationIds.HEADER, "abc-12345-def");
    var response = new MockHttpServletResponse();
    AtomicReference<String> seenInChain = new AtomicReference<>();

    new CorrelationIdFilter()
        .doFilter(
            request,
            response,
            new MockFilterChain() {
              @Override
              public void doFilter(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res) {
                seenInChain.set(MDC.get(CorrelationIds.MDC_KEY));
              }
            });

    assertThat(seenInChain.get()).isEqualTo("abc-12345-def");
    assertThat(response.getHeader(CorrelationIds.HEADER)).isEqualTo("abc-12345-def");
    assertThat(MDC.get(CorrelationIds.MDC_KEY)).as("MDC cleaned after request").isNull();
  }

  @Test
  void filterReplacesMissingOrMalformedIds() throws Exception {
    for (String bad : new String[] {null, "short", "has spaces and \n newline", "x".repeat(200)}) {
      var request = new MockHttpServletRequest("GET", "/api/v1/x");
      if (bad != null) {
        request.addHeader(CorrelationIds.HEADER, bad.replace("\n", ""));
      }
      var response = new MockHttpServletResponse();
      new CorrelationIdFilter().doFilter(request, response, new MockFilterChain());
      String id = response.getHeader(CorrelationIds.HEADER);
      assertThat(id).matches("^[0-9a-f-]{36}$");
    }
  }

  @Test
  void apiExceptionBecomesStandardErrorBodyWithCorrelationId() {
    MDC.put(CorrelationIds.MDC_KEY, "corr-1234-abcd");
    try {
      var request = new MockHttpServletRequest("POST", "/api/v1/things");
      var result =
          new GlobalExceptionHandler()
              .handleApi(new ApiException(HttpStatus.CONFLICT, "DUPLICATE", "Already exists"), request);
      assertThat(result.getStatusCode().value()).isEqualTo(409);
      ApiError body = result.getBody();
      assertThat(body).isNotNull();
      assertThat(body.code()).isEqualTo("DUPLICATE");
      assertThat(body.path()).isEqualTo("/api/v1/things");
      assertThat(body.correlationId()).isEqualTo("corr-1234-abcd");
    } finally {
      MDC.clear();
    }
  }

  @Test
  void unexpectedErrorsGetA500WithoutLeakingInternals() {
    var request = new MockHttpServletRequest("GET", "/api/v1/boom");
    var result =
        new GlobalExceptionHandler().handleUnexpected(new IllegalStateException("db password=secret"), request);
    assertThat(result.getStatusCode().value()).isEqualTo(500);
    assertThat(result.getBody().message()).doesNotContain("secret");
    assertThat(result.getBody().code()).isEqualTo("INTERNAL_ERROR");
  }

  @Test
  void responseStatusExceptionKeepsItsStatus() {
    var request = new MockHttpServletRequest("GET", "/api/v1/missing");
    var result =
        new GlobalExceptionHandler()
            .handleStatus(new ResponseStatusException(HttpStatus.NOT_FOUND, "No such ping"), request);
    assertThat(result.getStatusCode().value()).isEqualTo(404);
    assertThat(result.getBody().message()).isEqualTo("No such ping");
  }
}
