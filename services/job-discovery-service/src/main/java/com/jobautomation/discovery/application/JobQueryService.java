package com.jobautomation.discovery.application;

import com.jobautomation.common.web.ApiException;
import com.jobautomation.discovery.api.Dtos.JobDetail;
import com.jobautomation.discovery.api.Dtos.JobListingInfo;
import com.jobautomation.discovery.api.Dtos.JobSummary;
import com.jobautomation.discovery.api.Dtos.PageDto;
import com.jobautomation.discovery.domain.Job;
import com.jobautomation.discovery.domain.JobStatus;
import com.jobautomation.discovery.domain.Repositories.JobListingRepository;
import com.jobautomation.discovery.domain.Repositories.JobRepository;
import com.jobautomation.discovery.sources.WorkMode;
import jakarta.persistence.criteria.Predicate;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read side: search and detail of discovered jobs. */
@Service
public class JobQueryService {

  /** Filters of the job list; every field is optional. */
  public record Query(String text, String status, String workMode, String companyId, Integer newSinceDays) {}

  private static final Set<String> SORTABLE = Set.of("postedAt", "firstSeenAt", "lastSeenAt", "companyName", "title");

  private final JobRepository jobs;
  private final JobListingRepository listings;

  public JobQueryService(JobRepository jobs, JobListingRepository listings) {
    this.jobs = jobs;
    this.listings = listings;
  }

  @Transactional(readOnly = true)
  public PageDto<JobSummary> search(String userId, Query q, int page, int size, String sort) {
    int safeSize = Math.min(Math.max(size, 1), 100);
    PageRequest pageable = PageRequest.of(Math.max(page, 0), safeSize, parseSort(sort));
    return PageDto.of(jobs.findAll(specification(userId, q), pageable).map(JobSummary::of));
  }

  @Transactional(readOnly = true)
  public JobDetail get(String userId, String id) {
    Job job = jobs.findByIdAndUserId(id, userId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "JOB_NOT_FOUND", "No such job"));
    List<JobListingInfo> sources = listings.findByJobId(job.getId()).stream().map(l -> new JobListingInfo(l.getSourceType().name(), l.getBoardToken(), l.getExternalId(), l.getUrl(), l.getLastSeenAt())).toList();
    return new JobDetail(JobSummary.of(job), job.getDescriptionText(), job.getCompanyId(), job.getClosedAt(), sources);
  }

  static Specification<Job> specification(String userId, Query q) {
    return (root, query, cb) -> {
      List<Predicate> p = new ArrayList<>();
      p.add(cb.equal(root.get("userId"), userId));
      String status = q.status() == null || q.status().isBlank() ? "ACTIVE" : q.status().toUpperCase(Locale.ROOT);
      if (!status.equals("ALL")) {
        try {
          p.add(cb.equal(root.get("status"), JobStatus.valueOf(status)));
        } catch (IllegalArgumentException e) {
          throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Request validation failed", List.of("status: use ACTIVE, CLOSED or ALL"));
        }
      }
      if (q.workMode() != null && !q.workMode().isBlank()) {
        try {
          p.add(cb.equal(root.get("workMode"), WorkMode.valueOf(q.workMode().toUpperCase(Locale.ROOT))));
        } catch (IllegalArgumentException e) {
          throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Request validation failed", List.of("workMode: use REMOTE, HYBRID, ONSITE or UNKNOWN"));
        }
      }
      if (q.companyId() != null && !q.companyId().isBlank()) {
        p.add(cb.equal(root.get("companyId"), q.companyId()));
      }
      if (q.newSinceDays() != null && q.newSinceDays() > 0) {
        p.add(cb.greaterThanOrEqualTo(root.get("firstSeenAt"), Instant.now().minus(Duration.ofDays(q.newSinceDays()))));
      }
      if (q.text() != null && !q.text().isBlank()) {
        String like = "%" + escapeLike(q.text().strip().toLowerCase(Locale.ROOT)) + "%";
        p.add(cb.or(cb.like(cb.lower(root.get("title")), like, '\\'), cb.like(cb.lower(root.get("companyName")), like, '\\'), cb.like(cb.lower(root.get("locationText")), like, '\\')));
      }
      return cb.and(p.toArray(Predicate[]::new));
    };
  }

  static Sort parseSort(String sort) {
    String field = "firstSeenAt";
    Sort.Direction direction = Sort.Direction.DESC;
    if (sort != null && !sort.isBlank()) {
      String[] parts = sort.split(",");
      if (!SORTABLE.contains(parts[0])) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Request validation failed", List.of("sort: use one of " + String.join(", ", SORTABLE.stream().sorted().toList())));
      }
      field = parts[0];
      if (parts.length > 1) direction = parts[1].equalsIgnoreCase("asc") ? Sort.Direction.ASC : Sort.Direction.DESC;
    }
    return Sort.by(direction, field).and(Sort.by(Sort.Direction.ASC, "id"));
  }

  private static String escapeLike(String s) {
    return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
  }
}
