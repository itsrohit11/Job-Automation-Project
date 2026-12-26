package com.jobautomation.analysis.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public final class Repositories {

  private Repositories() {}

  public interface JobAnalysisRepository extends JpaRepository<JobAnalysis, String>, JpaSpecificationExecutor<JobAnalysis> {
    Optional<JobAnalysis> findByJobId(String jobId);

    Optional<JobAnalysis> findByIdAndUserId(String id, String userId);

    Optional<JobAnalysis> findByJobIdAndUserId(String jobId, String userId);

    List<JobAnalysis> findTop5ByStatusAndNextAttemptAtLessThanEqualOrderByNextAttemptAtAsc(AnalysisStatus status, Instant now);

    long countByStatus(AnalysisStatus status);

  }

  public interface ClaudeCallRepository extends JpaRepository<ClaudeCall, String> {
    @Query("select coalesce(sum(c.costUsd), 0) from ClaudeCall c where c.period = :period")
    BigDecimal spent(@Param("period") String period);

    @Query("select count(c) from ClaudeCall c where c.period = :period")
    long calls(@Param("period") String period);

    @Query("select coalesce(sum(c.inputTokens), 0) from ClaudeCall c where c.period = :period")
    long inputTokens(@Param("period") String period);

    @Query("select coalesce(sum(c.outputTokens), 0) from ClaudeCall c where c.period = :period")
    long outputTokens(@Param("period") String period);
  }
}
