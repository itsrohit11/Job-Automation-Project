package com.jobautomation.discovery.api;

import com.jobautomation.discovery.api.Dtos.JobDetail;
import com.jobautomation.discovery.api.Dtos.JobSummary;
import com.jobautomation.discovery.api.Dtos.PageDto;
import com.jobautomation.discovery.application.JobQueryService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/jobs")
public class JobController {

  private final JobQueryService service;

  public JobController(JobQueryService service) {
    this.service = service;
  }

  /** Discovered jobs. status = ACTIVE (default), CLOSED or ALL; sort = field,asc|desc (postedAt, firstSeenAt, lastSeenAt, companyName, title). */
  @GetMapping
  public PageDto<JobSummary> list(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(required = false) String q,
      @RequestParam(required = false) String status,
      @RequestParam(required = false) String workMode,
      @RequestParam(required = false) String companyId,
      @RequestParam(required = false) Integer newSinceDays,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size,
      @RequestParam(required = false) String sort) {
    return service.search(jwt.getSubject(), new JobQueryService.Query(q, status, workMode, companyId, newSinceDays), page, size, sort);
  }

  @GetMapping("/{id}")
  public JobDetail get(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
    return service.get(jwt.getSubject(), id);
  }
}
