package com.jobautomation.discovery.api;

import com.jobautomation.common.web.ApiException;
import com.jobautomation.discovery.api.Dtos.PageDto;
import com.jobautomation.discovery.api.Dtos.RunDetail;
import com.jobautomation.discovery.api.Dtos.RunSourceEntry;
import com.jobautomation.discovery.api.Dtos.RunSummary;
import com.jobautomation.discovery.application.DiscoveryService;
import com.jobautomation.discovery.domain.DiscoveryRun;
import com.jobautomation.discovery.domain.Repositories.DiscoveryRunRepository;
import com.jobautomation.discovery.domain.Repositories.DiscoveryRunSourceRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/discovery/runs")
public class DiscoveryController {

  private final DiscoveryService service;
  private final DiscoveryRunRepository runs;
  private final DiscoveryRunSourceRepository sources;

  public DiscoveryController(DiscoveryService service, DiscoveryRunRepository runs, DiscoveryRunSourceRepository sources) {
    this.service = service;
    this.runs = runs;
    this.sources = sources;
  }

  /** Starts a run now. Answers at once (202) with the run in status RUNNING; poll the run for the result. */
  @PostMapping
  @ResponseStatus(HttpStatus.ACCEPTED)
  public RunSummary start(@AuthenticationPrincipal Jwt jwt) {
    DiscoveryRun run = service.startManual(jwt.getSubject());
    return RunSummary.of(run);
  }

  @GetMapping
  public PageDto<RunSummary> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
    var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(Sort.Direction.DESC, "startedAt"));
    return PageDto.of(runs.findByUserId(jwt.getSubject(), pageable).map(RunSummary::of));
  }

  @GetMapping("/{id}")
  public RunDetail get(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
    DiscoveryRun run = runs.findByIdAndUserId(id, jwt.getSubject()).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "RUN_NOT_FOUND", "No such run"));
    return new RunDetail(RunSummary.of(run), sources.findByRunIdOrderByCompanyNameAsc(run.getId()).stream().map(RunSourceEntry::of).toList());
  }
}
