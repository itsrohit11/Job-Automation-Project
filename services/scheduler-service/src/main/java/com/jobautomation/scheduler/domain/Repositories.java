package com.jobautomation.scheduler.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public final class Repositories {

  private Repositories() {}

  public interface ScheduleRepository extends JpaRepository<Schedule, String> {
    List<Schedule> findByUserIdOrderByNameAsc(String userId);

    List<Schedule> findByEnabledTrue();

    Optional<Schedule> findByIdAndUserId(String id, String userId);

    long countByUserId(String userId);
  }

  public interface ScheduleRunRepository extends JpaRepository<ScheduleRun, String> {
    boolean existsByScheduleIdAndSlotAt(String scheduleId, Instant slotAt);

    List<ScheduleRun> findByScheduleIdAndStatus(String scheduleId, RunStatus status);

    List<ScheduleRun> findByStatus(RunStatus status);

    Page<ScheduleRun> findByScheduleIdIn(List<String> scheduleIds, Pageable pageable);
  }
}
