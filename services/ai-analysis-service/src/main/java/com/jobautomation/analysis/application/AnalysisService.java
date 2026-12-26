package com.jobautomation.analysis.application;

import com.jobautomation.analysis.api.Dtos;
import com.jobautomation.analysis.domain.AnalysisStatus;
import com.jobautomation.analysis.domain.JobAnalysis;
import com.jobautomation.analysis.domain.Repositories;
import com.jobautomation.analysis.messaging.AnalysisMessaging;
import com.jobautomation.common.web.ApiException;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Queue entries and queries. Calling the model is the worker's job. */
@Service
public class AnalysisService {

  private static final Logger log = LoggerFactory.getLogger(AnalysisService.class);
  private static final Set<String> SORTABLE = Set.of("score", "completedAt", "createdAt");

  private final Repositories.JobAnalysisRepository analyses;
  private final JobClient jobs;
  private final JsonMapper json;

  public AnalysisService(Repositories.JobAnalysisRepository analyses, JobClient jobs, JsonMapper json) {
    this.analyses = analyses;
    this.jobs = jobs;
    this.json = json;
  }

  /** From a JobDiscovered event. Idempotent: one analysis per job. */
  @Transactional
  public void enqueue(AnalysisMessaging.JobDiscovered job) {
    if (analyses.findByJobId(job.jobId()).isPresent()) {
      log.atInfo().addKeyValue("jobId", job.jobId()).log("Job already queued for analysis");
      return;
    }
    try {
      analyses.saveAndFlush(new JobAnalysis(job.userId(), job.jobId(), job.title(), job.companyName(), job.url()));
      log.atInfo().addKeyValue("jobId", job.jobId()).log("Job queued for analysis");
    } catch (DataIntegrityViolationException raceWithAnotherDelivery) {
      log.atInfo().addKeyValue("jobId", job.jobId()).log("Job already queued for analysis");
    }
  }

  /** Analyse a job by hand (a job found before this service existed, or one you want analysed again after a failure). */
  @Transactional
  public JobAnalysis enqueueManual(String userId, String jobId) {
    JobAnalysis existing = analyses.findByJobIdAndUserId(jobId, userId).orElse(null);
    if (existing != null) {
      if (existing.getStatus() == AnalysisStatus.FAILED) existing.requeue();
      return existing;
    }
    JobClient.Job job;
    try {
      job = jobs.fetch(jobId);
    } catch (UpstreamException e) {
      throw e.notFound() ? new ApiException(HttpStatus.NOT_FOUND, "JOB_NOT_FOUND", "No such job") : new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "JOB_SERVICE_UNAVAILABLE", e.getMessage());
    }
    if (!userId.equals(job.userId())) {
      throw new ApiException(HttpStatus.NOT_FOUND, "JOB_NOT_FOUND", "No such job");
    }
    return analyses.save(new JobAnalysis(userId, jobId, job.title(), job.companyName(), job.applyUrl()));
  }

  /** Put a finished or failed analysis back in the queue (it will be paid for again). */
  @Transactional
  public JobAnalysis requeue(String userId, String id) {
    JobAnalysis a = analyses.findByIdAndUserId(id, userId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ANALYSIS_NOT_FOUND", "No such analysis"));
    a.requeue();
    return a;
  }

  @Transactional(readOnly = true)
  public Dtos.PageDto<Dtos.AnalysisSummary> list(String userId, String status, Integer minScore, int page, int size, String sort) {
    AnalysisStatus wanted = null;
    if (status != null && !status.isBlank() && !status.equalsIgnoreCase("ALL")) {
      try {
        wanted = AnalysisStatus.valueOf(status.toUpperCase(Locale.ROOT));
      } catch (IllegalArgumentException e) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Request validation failed", List.of("status: use PENDING, DONE, FAILED or ALL"));
      }
    }
    final AnalysisStatus statusFilter = wanted;
    Specification<JobAnalysis> spec =
        (root, query, cb) -> {
          List<Predicate> p = new ArrayList<>();
          p.add(cb.equal(root.get("userId"), userId));
          if (statusFilter != null) p.add(cb.equal(root.get("status"), statusFilter));
          if (minScore != null) p.add(cb.greaterThanOrEqualTo(root.get("score"), minScore));
          return cb.and(p.toArray(Predicate[]::new));
        };
    int safeSize = Math.max(1, Math.min(size, 100));
    return Dtos.PageDto.of(analyses.findAll(spec, PageRequest.of(Math.max(0, page), safeSize, parseSort(sort))).map(Dtos.AnalysisSummary::of));
  }

  @Transactional(readOnly = true)
  public Dtos.AnalysisDetail get(String userId, String id) {
    return detail(analyses.findByIdAndUserId(id, userId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ANALYSIS_NOT_FOUND", "No such analysis")));
  }

  @Transactional(readOnly = true)
  public Dtos.AnalysisDetail getByJob(String userId, String jobId) {
    return detail(analyses.findByJobIdAndUserId(jobId, userId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ANALYSIS_NOT_FOUND", "This job has not been analysed")));
  }

  Dtos.AnalysisDetail detail(JobAnalysis a) {
    JsonNode result = a.getResultJson() == null ? null : json.readTree(a.getResultJson());
    return new Dtos.AnalysisDetail(Dtos.AnalysisSummary.of(a), a.getApplyUrl(), a.getModelId(), a.getPromptVersion(), result);
  }

  static Sort parseSort(String sort) {
    String field = "createdAt";
    Sort.Direction direction = Sort.Direction.DESC;
    if (sort != null && !sort.isBlank()) {
      String[] parts = sort.split(",");
      if (!SORTABLE.contains(parts[0])) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Request validation failed", List.of("sort: use one of completedAt, createdAt, score"));
      }
      field = parts[0];
      if (parts.length > 1) direction = parts[1].equalsIgnoreCase("asc") ? Sort.Direction.ASC : Sort.Direction.DESC;
    }
    return Sort.by(direction, field).and(Sort.by(Sort.Direction.ASC, "id"));
  }
}
