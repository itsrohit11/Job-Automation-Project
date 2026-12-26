package com.jobautomation.scheduler.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** When job discovery runs: local times of day in a time zone. */
@Entity
@Table(name = "schedule")
public class Schedule {

  @Id
  @Column(length = 36, nullable = false)
  private String id;

  @Column(name = "user_id", length = 36, nullable = false)
  private String userId;

  @Column(length = 100, nullable = false)
  private String name;

  /** "09:00,18:00" */
  @Column(name = "run_times", length = 100, nullable = false)
  private String runTimes;

  @Column(length = 60, nullable = false)
  private String timezone;

  @Column(nullable = false)
  private boolean enabled = true;

  @Column(name = "catch_up_hours", nullable = false)
  private int catchUpHours = 12;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  @Version private long version;

  protected Schedule() {}

  public Schedule(String userId, String name, String runTimes, String timezone, boolean enabled, int catchUpHours) {
    this.id = UUID.randomUUID().toString();
    this.userId = userId;
    this.name = name;
    this.runTimes = runTimes;
    this.timezone = timezone;
    this.enabled = enabled;
    this.catchUpHours = catchUpHours;
    this.createdAt = Instant.now();
    this.updatedAt = this.createdAt;
  }

  public void update(String runTimes, String timezone, boolean enabled, int catchUpHours) {
    this.runTimes = runTimes;
    this.timezone = timezone;
    this.enabled = enabled;
    this.catchUpHours = catchUpHours;
    this.updatedAt = Instant.now();
  }

  public List<LocalTime> times() {
    return Arrays.stream(runTimes.split(",")).map(String::strip).filter(s -> !s.isEmpty()).map(LocalTime::parse).toList();
  }

  public ZoneId zone() {
    return ZoneId.of(timezone);
  }

  /** Slots before this moment never run retroactively: a newly created, edited or re-enabled schedule starts "now". */
  public Instant effectiveFrom() {
    return updatedAt;
  }

  public String getId() { return id; }
  public String getUserId() { return userId; }
  public String getName() { return name; }
  public String getRunTimes() { return runTimes; }
  public String getTimezone() { return timezone; }
  public boolean isEnabled() { return enabled; }
  public int getCatchUpHours() { return catchUpHours; }
  public Instant getCreatedAt() { return createdAt; }
  public Instant getUpdatedAt() { return updatedAt; }
}
