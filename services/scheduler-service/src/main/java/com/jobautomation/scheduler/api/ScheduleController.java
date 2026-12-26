package com.jobautomation.scheduler.api;

import com.jobautomation.scheduler.api.Dtos.PageDto;
import com.jobautomation.scheduler.api.Dtos.RunView;
import com.jobautomation.scheduler.api.Dtos.ScheduleUpdate;
import com.jobautomation.scheduler.api.Dtos.ScheduleView;
import com.jobautomation.scheduler.application.ScheduleService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/schedules")
public class ScheduleController {

  private final ScheduleService service;

  public ScheduleController(ScheduleService service) {
    this.service = service;
  }

  /** The schedule(s) of the signed-in user; the default one (09:00 and 18:00 IST) is created on first use. */
  @GetMapping
  public List<ScheduleView> list(@AuthenticationPrincipal Jwt jwt) {
    return service.list(jwt.getSubject());
  }

  @PutMapping("/{id}")
  public ScheduleView update(@AuthenticationPrincipal Jwt jwt, @PathVariable String id, @Valid @RequestBody ScheduleUpdate request) {
    return service.update(jwt.getSubject(), id, request);
  }

  /** Asks for a discovery run now (answered at once, 202; the result arrives in the history). */
  @PostMapping("/{id}/run-now")
  @ResponseStatus(HttpStatus.ACCEPTED)
  public RunView runNow(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
    return service.runNow(jwt.getSubject(), id);
  }

  @GetMapping("/runs")
  public PageDto<RunView> history(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
    return service.history(jwt.getSubject(), page, size);
  }
}
