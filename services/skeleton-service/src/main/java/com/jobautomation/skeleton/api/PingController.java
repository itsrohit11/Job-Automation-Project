package com.jobautomation.skeleton.api;

import com.jobautomation.common.web.CorrelationIds;
import com.jobautomation.skeleton.application.PingService;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/skeleton")
public class PingController {

  private final PingService service;

  public PingController(PingService service) {
    this.service = service;
  }

  /** Cheapest possible end-to-end check: browser/curl → gateway → registry lookup → service. */
  @GetMapping("/ping")
  public StatusResponse ping() {
    return new StatusResponse("UP", "skeleton-service", CorrelationIds.current(), Instant.now());
  }

  @PostMapping("/pings")
  public ResponseEntity<PingResponse> create(@Valid @RequestBody CreatePingRequest request) {
    var record = service.create(request.message(), request.failRequested());
    return ResponseEntity.created(URI.create("/api/v1/skeleton/pings/" + record.getId()))
        .body(PingResponse.from(record));
  }

  @GetMapping("/pings")
  public List<PingResponse> list() {
    return service.latest().stream().map(PingResponse::from).toList();
  }

  @GetMapping("/pings/{id}")
  public PingResponse get(@PathVariable String id) {
    return PingResponse.from(service.get(id));
  }

  public record StatusResponse(String status, String service, String correlationId, Instant time) {}
}
