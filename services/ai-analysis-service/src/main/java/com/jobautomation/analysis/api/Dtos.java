package com.jobautomation.analysis.api;

import com.jobautomation.analysis.domain.JobAnalysis;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Page;
import tools.jackson.databind.JsonNode;

public final class Dtos {

  private Dtos() {}

  public record PageDto<T>(List<T> items, int page, int size, long totalItems, int totalPages) {
    public static <T> PageDto<T> of(Page<T> p) {
      return new PageDto<>(p.getContent(), p.getNumber(), p.getSize(), p.getTotalElements(), p.getTotalPages());
    }
  }

  public record AnalysisSummary(
      String id,
      String jobId,
      String jobTitle,
      String companyName,
      String status,
      Integer score,
      String recommendation,
      int attempts,
      String errorCode,
      String errorMessage,
      Instant createdAt,
      Instant completedAt) {
    public static AnalysisSummary of(JobAnalysis a) {
      return new AnalysisSummary(a.getId(), a.getJobId(), a.getJobTitle(), a.getCompanyName(), a.getStatus().name(), a.getScore(), a.getRecommendation(), a.getAttempts(), a.getErrorCode(), a.getErrorMessage(), a.getCreatedAt(), a.getCompletedAt());
    }
  }

  /** {@code result} is plain data (text and numbers); show it as text, never as HTML. */
  public record AnalysisDetail(AnalysisSummary analysis, String applyUrl, String modelId, String promptVersion, JsonNode result) {}

  public record CreateAnalysis(@NotBlank @Size(max = 36) String jobId) {}

  public record AiStatus(String apiHost, String model, String promptVersion, boolean workerEnabled, boolean paused, String pausedReason, Instant pausedUntil, long pending, long done, long failed) {}
}
