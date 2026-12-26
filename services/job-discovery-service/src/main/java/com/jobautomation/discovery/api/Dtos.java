package com.jobautomation.discovery.api;

import com.jobautomation.discovery.domain.DiscoveryRun;
import com.jobautomation.discovery.domain.DiscoveryRunSource;
import com.jobautomation.discovery.domain.Job;
import com.jobautomation.discovery.domain.WatchlistCompany;
import com.jobautomation.discovery.sources.SourceType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.springframework.data.domain.Page;

/** Request and response shapes of this service (see docs/API_DOCUMENTATION.md). */
public final class Dtos {

  private Dtos() {}

  public record PageDto<T>(List<T> items, int page, int size, long totalItems, int totalPages) {
    public static <T> PageDto<T> of(Page<T> p) {
      return new PageDto<>(p.getContent(), p.getNumber(), p.getSize(), p.getTotalElements(), p.getTotalPages());
    }
  }

  // ---- watchlist ---------------------------------------------------------------------------------------
  /** Either {@code boardUrl} (the careers-page link) or both {@code sourceType} and {@code boardToken}. */
  public record WatchlistCreate(
      @Size(max = 300) String boardUrl,
      SourceType sourceType,
      @Size(max = 100) String boardToken,
      @Size(max = 200) String name,
      Boolean enabled,
      @Size(max = 500) String notes) {}

  public record WatchlistUpdate(@NotBlank @Size(max = 200) String name, Boolean enabled, @Size(max = 500) String notes) {}

  public record WatchlistEntry(
      String id,
      String name,
      SourceType sourceType,
      String sourceLabel,
      String boardToken,
      boolean enabled,
      String notes,
      Instant lastCheckedAt,
      String lastStatus,
      String lastError,
      Integer lastJobCount) {
    public static WatchlistEntry of(WatchlistCompany c) {
      return new WatchlistEntry(c.getId(), c.getName(), c.getSourceType(), c.getSourceType().label(), c.getBoardToken(), c.isEnabled(), c.getNotes(), c.getLastCheckedAt(), c.getLastStatus(), c.getLastError(), c.getLastJobCount());
    }
  }

  // ---- jobs --------------------------------------------------------------------------------------------
  public record JobSummary(
      String id,
      String companyName,
      String title,
      String location,
      String workMode,
      String department,
      String employmentType,
      String applyUrl,
      Instant postedAt,
      Instant firstSeenAt,
      Instant lastSeenAt,
      String status,
      String matchedRole,
      List<String> matchedSkills) {
    public static JobSummary of(Job j) {
      return new JobSummary(j.getId(), j.getCompanyName(), j.getTitle(), j.getLocationText(), j.getWorkMode().name(), j.getDepartment(), j.getEmploymentType(), j.getApplyUrl(), j.getPostedAt(), j.getFirstSeenAt(), j.getLastSeenAt(), j.getStatus().name(), j.getMatchedRole(), skills(j.getMatchedSkills()));
    }
  }

  public record JobListingInfo(String source, String boardToken, String externalId, String url, Instant lastSeenAt) {}

  public record JobDetail(JobSummary job, String description, String companyId, Instant closedAt, List<JobListingInfo> listings) {}

  static List<String> skills(String csv) {
    return csv == null || csv.isBlank() ? List.of() : Arrays.stream(csv.split(",")).map(String::strip).filter(s -> !s.isEmpty()).toList();
  }

  // ---- runs --------------------------------------------------------------------------------------------
  public record RunSummary(
      String id,
      String trigger,
      String status,
      String correlationId,
      String scheduleRunId,
      Instant startedAt,
      Instant finishedAt,
      Long durationMs,
      int companiesTotal,
      int companiesOk,
      int companiesFailed,
      int jobsFetched,
      int jobsMatched,
      int jobsNew,
      int jobsUpdated,
      int jobsClosed,
      String message) {
    public static RunSummary of(DiscoveryRun r) {
      return new RunSummary(r.getId(), r.getTriggerType().name(), r.getStatus().name(), r.getCorrelationId(), r.getScheduleRunId(), r.getStartedAt(), r.getFinishedAt(), r.getDurationMs(), r.getCompaniesTotal(), r.getCompaniesOk(), r.getCompaniesFailed(), r.getJobsFetched(), r.getJobsMatched(), r.getJobsNew(), r.getJobsUpdated(), r.getJobsClosed(), r.getMessage());
    }
  }

  public record RunSourceEntry(
      String companyName,
      String source,
      String boardToken,
      String status,
      int fetched,
      int matched,
      int newJobs,
      int updatedJobs,
      int closedJobs,
      /** JSON object text: rejection reason → count. */
      String rejected,
      String message,
      Long durationMs) {
    public static RunSourceEntry of(DiscoveryRunSource s) {
      return new RunSourceEntry(s.getCompanyName(), s.getSourceType().name(), s.getBoardToken(), s.getStatus(), s.getFetched(), s.getMatched(), s.getNewJobs(), s.getUpdatedJobs(), s.getClosedJobs(), s.getRejectedJson(), s.getErrorMessage(), s.getDurationMs());
    }
  }

  public record RunDetail(RunSummary run, List<RunSourceEntry> sources) {}

  // ---- sources -----------------------------------------------------------------------------------------
  /** Honest overview of where jobs can come from. {@code level}: AUTOMATED, PLANNED or NOT_AUTOMATED. */
  public record SourceInfo(String id, String name, String level, String description) {}
}
