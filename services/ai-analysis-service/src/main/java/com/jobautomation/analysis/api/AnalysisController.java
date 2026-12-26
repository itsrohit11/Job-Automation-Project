package com.jobautomation.analysis.api;

import com.jobautomation.analysis.application.AnalysisService;
import com.jobautomation.analysis.application.AnalysisWorker;
import com.jobautomation.analysis.application.BudgetService;
import com.jobautomation.analysis.config.AiProperties;
import com.jobautomation.analysis.domain.AnalysisStatus;
import com.jobautomation.analysis.domain.Repositories;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class AnalysisController {

  private final AnalysisService service;
  private final BudgetService budget;
  private final AnalysisWorker worker;
  private final AiProperties props;
  private final Repositories.JobAnalysisRepository analyses;

  public AnalysisController(AnalysisService service, BudgetService budget, AnalysisWorker worker, AiProperties props, Repositories.JobAnalysisRepository analyses) {
    this.service = service;
    this.budget = budget;
    this.worker = worker;
    this.props = props;
    this.analyses = analyses;
  }

  /** Analyses of your jobs. status = PENDING, DONE, FAILED or ALL (default); sort = score|completedAt|createdAt[,asc|desc]. */
  @GetMapping("/analyses")
  public Dtos.PageDto<Dtos.AnalysisSummary> list(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(required = false) String status,
      @RequestParam(required = false) Integer minScore,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size,
      @RequestParam(required = false) String sort) {
    return service.list(jwt.getSubject(), status, minScore, page, size, sort);
  }

  @GetMapping("/analyses/{id}")
  public Dtos.AnalysisDetail get(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
    return service.get(jwt.getSubject(), id);
  }

  @GetMapping("/analyses/by-job/{jobId}")
  public Dtos.AnalysisDetail byJob(@AuthenticationPrincipal Jwt jwt, @PathVariable String jobId) {
    return service.getByJob(jwt.getSubject(), jobId);
  }

  /** Ask for an analysis of a job that has none yet (or re-queue one that failed). */
  @PostMapping("/analyses")
  @ResponseStatus(HttpStatus.ACCEPTED)
  public Dtos.AnalysisSummary create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Dtos.CreateAnalysis body) {
    return Dtos.AnalysisSummary.of(service.enqueueManual(jwt.getSubject(), body.jobId()));
  }

  /** Analyse again (a finished or failed analysis goes back in the queue and is paid for again). */
  @PostMapping("/analyses/{id}/requeue")
  @ResponseStatus(HttpStatus.ACCEPTED)
  public Dtos.AnalysisSummary requeue(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
    return Dtos.AnalysisSummary.of(service.requeue(jwt.getSubject(), id));
  }

  /** This month's spending against the cap. */
  @GetMapping("/ai/usage")
  public BudgetService.Usage usage() {
    return budget.usage();
  }

  @GetMapping("/ai/status")
  public Dtos.AiStatus status() {
    var pause = worker.pause();
    return new Dtos.AiStatus(
        apiHost(),
        props.getModel(),
        props.getPromptVersion(),
        props.isWorkerEnabled(),
        pause != null,
        pause == null ? null : pause.reason(),
        pause == null ? null : pause.until(),
        analyses.countByStatus(AnalysisStatus.PENDING),
        analyses.countByStatus(AnalysisStatus.DONE),
        analyses.countByStatus(AnalysisStatus.FAILED));
  }

  /** Host of the Claude API endpoint (no path, no key), so a test setup that points at a fake server is recognisable. */
  private String apiHost() {
    try {
      java.net.URI uri = java.net.URI.create(props.getBaseUrl());
      return uri.getHost() + (uri.getPort() > 0 ? ":" + uri.getPort() : "");
    } catch (RuntimeException e) {
      return "invalid";
    }
  }
}
