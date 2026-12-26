package com.jobautomation.skeleton.api;

import com.jobautomation.common.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;

/**
 * Endpoints that exist only to prove logging and error handling work (Prompt §15.8). They are not
 * loaded under the {@code prod} profile and are deleted together with this service.
 */
@RestController
@RequestMapping("/api/v1/skeleton/diagnostics")
@Profile("!prod")
public class DiagnosticsController {

  private static final Logger log = LoggerFactory.getLogger(DiagnosticsController.class);

  /** Unexpected exception: expect a 500 in the standard error body and a stack trace in error.log. */
  @GetMapping("/fail")
  public String fail() {
    throw new IllegalStateException("Simulated unexpected failure (diagnostics)");
  }

  /** Writes a log line full of fake secrets: none of them may appear in any log output. */
  @PostMapping("/log-sample")
  public ResponseEntity<Void> logSample() {
    log.info(
        "masking sample password=Sup3rSecret! Authorization: Bearer abcdef1234567890xyz "
            + "api_key=sk-ant-api03-ABCDEFGH12345678 contact rohit.sample@example.com Cookie: JSESSIONID=SESSIONSECRET; a=b");
    return ResponseEntity.noContent().build();
  }

  /** Failed call to an unreachable external system: expect an ERROR record and a 502 response. */
  @GetMapping("/external-failure")
  public String externalFailure() {
    try {
      return RestClient.create().get().uri("http://localhost:9/unreachable").retrieve().body(String.class);
    } catch (RuntimeException ex) {
      log.atError()
          .addKeyValue("target", "http://localhost:9/unreachable")
          .setCause(ex)
          .log("External API call failed");
      throw new ApiException(HttpStatus.BAD_GATEWAY, "EXTERNAL_CALL_FAILED", "The external system could not be reached");
    }
  }
}
