package com.jobautomation.discovery.api;

import com.jobautomation.common.web.ApiException;
import com.jobautomation.discovery.domain.Job;
import com.jobautomation.discovery.domain.Repositories;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Service-to-service read of one job (with its full description). Requires a service token (role SERVICE) and is
 * not routed by the gateway. The event only carries the job id; consumers fetch the text here, so a large
 * description never travels through the broker.
 */
@RestController
@RequestMapping("/api/v1/internal/jobs")
public class InternalJobController {

  public record InternalJob(
      String id,
      String userId,
      String companyName,
      String title,
      String location,
      String workMode,
      String department,
      String employmentType,
      String description,
      String applyUrl,
      Instant postedAt,
      String status) {}

  private final Repositories.JobRepository jobs;

  public InternalJobController(Repositories.JobRepository jobs) {
    this.jobs = jobs;
  }

  @GetMapping("/{id}")
  @Transactional(readOnly = true)
  public InternalJob get(@PathVariable String id) {
    Job j = jobs.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "JOB_NOT_FOUND", "No such job"));
    return new InternalJob(
        j.getId(),
        j.getUserId(),
        j.getCompanyName(),
        j.getTitle(),
        j.getLocationText(),
        j.getWorkMode() == null ? null : j.getWorkMode().name(),
        j.getDepartment(),
        j.getEmploymentType(),
        j.getDescriptionText(),
        j.getApplyUrl(),
        j.getPostedAt(),
        j.getStatus().name());
  }
}
