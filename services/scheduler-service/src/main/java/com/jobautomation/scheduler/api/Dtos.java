package com.jobautomation.scheduler.api;

import com.jobautomation.scheduler.domain.Schedule;
import com.jobautomation.scheduler.domain.ScheduleRun;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Page;

/** Request and response shapes (see docs/API_DOCUMENTATION.md). */
public final class Dtos {

  private Dtos() {}

  public record PageDto<T>(List<T> items, int page, int size, long totalItems, int totalPages) {
    public static <T> PageDto<T> of(Page<T> p) {
      return new PageDto<>(p.getContent(), p.getNumber(), p.getSize(), p.getTotalElements(), p.getTotalPages());
    }
  }

  /** {@code runTimes}: "HH:mm" local times, at most 12. {@code catchUpHours}: how late a missed slot may still run. */
  public record ScheduleUpdate(
      @NotEmpty @Size(max = 12) List<String> runTimes,
      @NotNull @Size(max = 60) String timezone,
      @NotNull Boolean enabled,
      @NotNull @Min(0) @Max(48) Integer catchUpHours) {}

  public record ScheduleView(String id, String name, List<String> runTimes, String timezone, boolean enabled, int catchUpHours, Instant nextRunAt, Instant updatedAt) {
    public static ScheduleView of(Schedule s, Instant nextRunAt) {
      return new ScheduleView(s.getId(), s.getName(), s.times().stream().map(Object::toString).toList(), s.getTimezone(), s.isEnabled(), s.getCatchUpHours(), nextRunAt, s.getUpdatedAt());
    }
  }

  public record RunView(
      String id,
      String scheduleId,
      Instant slotAt,
      String trigger,
      String status,
      Instant requestedAt,
      Instant finishedAt,
      String correlationId,
      String discoveryRunId,
      Integer companiesOk,
      Integer companiesFailed,
      Integer jobsFetched,
      Integer jobsMatched,
      Integer jobsNew,
      String message) {
    public static RunView of(ScheduleRun r) {
      return new RunView(r.getId(), r.getScheduleId(), r.getSlotAt(), r.getTriggerType().name(), r.getStatus().name(), r.getRequestedAt(), r.getFinishedAt(), r.getCorrelationId(), r.getDiscoveryRunId(), r.getCompaniesOk(), r.getCompaniesFailed(), r.getJobsFetched(), r.getJobsMatched(), r.getJobsNew(), r.getMessage());
    }
  }
}
