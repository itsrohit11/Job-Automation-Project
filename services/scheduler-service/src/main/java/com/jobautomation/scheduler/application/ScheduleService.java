package com.jobautomation.scheduler.application;

import com.jobautomation.common.messaging.OutboxService;
import com.jobautomation.common.web.ApiException;
import com.jobautomation.common.web.CorrelationIds;
import com.jobautomation.scheduler.api.Dtos.PageDto;
import com.jobautomation.scheduler.api.Dtos.RunView;
import com.jobautomation.scheduler.api.Dtos.ScheduleUpdate;
import com.jobautomation.scheduler.api.Dtos.ScheduleView;
import com.jobautomation.scheduler.config.SchedulerProperties;
import com.jobautomation.scheduler.domain.Repositories.ScheduleRepository;
import com.jobautomation.scheduler.domain.Repositories.ScheduleRunRepository;
import com.jobautomation.scheduler.domain.RunStatus;
import com.jobautomation.scheduler.domain.Schedule;
import com.jobautomation.scheduler.domain.ScheduleRun;
import com.jobautomation.scheduler.domain.TriggerType;
import com.jobautomation.scheduler.messaging.SchedulerMessaging;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The schedule and its history. Every planned slot is recorded exactly once (unique key), runs never overlap, a
 * missed slot is caught up (only the latest one, so a long absence does not cause a burst of runs), and a request
 * that gets no answer is closed as TIMED_OUT instead of blocking the schedule forever.
 */
@Service
public class ScheduleService {

  private static final Logger log = LoggerFactory.getLogger(ScheduleService.class);

  static final String DEFAULT_NAME = "Daily job discovery";
  static final String DEFAULT_TIMES = "09:00,18:00";   // decision D-15
  static final String DEFAULT_ZONE = "Asia/Kolkata";   // decision D-15 (IST)
  private static final Pattern HH_MM = Pattern.compile("^([01]\\d|2[0-3]):[0-5]\\d$");

  private final ScheduleRepository schedules;
  private final ScheduleRunRepository runs;
  private final OutboxService outbox;
  private final SchedulerProperties properties;

  public ScheduleService(ScheduleRepository schedules, ScheduleRunRepository runs, OutboxService outbox, SchedulerProperties properties) {
    this.schedules = schedules;
    this.runs = runs;
    this.outbox = outbox;
    this.properties = properties;
  }

  // ---- user-facing -------------------------------------------------------------------------------------
  @Transactional
  public List<ScheduleView> list(String userId) {
    ensureDefault(userId);
    Instant now = Instant.now();
    return schedules.findByUserIdOrderByNameAsc(userId).stream().map(s -> view(s, now)).toList();
  }

  @Transactional
  public ScheduleView update(String userId, String id, ScheduleUpdate request) {
    Schedule s = find(userId, id);
    List<String> times = validateTimes(request.runTimes());
    validateZone(request.timezone());
    s.update(String.join(",", times), request.timezone().strip(), request.enabled(), request.catchUpHours());
    schedules.save(s);
    log.atInfo().addKeyValue("scheduleId", id).addKeyValue("times", s.getRunTimes()).addKeyValue("enabled", s.isEnabled()).log("Schedule changed");
    return view(s, Instant.now());
  }

  @Transactional
  public RunView runNow(String userId, String id) {
    Schedule s = find(userId, id);
    if (hasOpenRequest(s.getId(), Instant.now())) {
      throw new ApiException(HttpStatus.CONFLICT, "RUN_IN_PROGRESS", "A run is already in progress. Wait for it to finish.");
    }
    return RunView.of(request(s, null, TriggerType.MANUAL));
  }

  @Transactional(readOnly = true)
  public PageDto<RunView> history(String userId, int page, int size) {
    List<String> ids = schedules.findByUserIdOrderByNameAsc(userId).stream().map(Schedule::getId).toList();
    if (ids.isEmpty()) return new PageDto<>(List.of(), 0, size, 0, 0);
    var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(Sort.Direction.DESC, "requestedAt"));
    return PageDto.of(runs.findByScheduleIdIn(ids, pageable).map(RunView::of));
  }

  // ---- used by the ticker ------------------------------------------------------------------------------
  /** Creates the default schedule when none exists yet. */
  @Transactional
  public void ensureDefault(String userId) {
    if (schedules.countByUserId(userId) == 0) {
      schedules.save(new Schedule(userId, DEFAULT_NAME, DEFAULT_TIMES, DEFAULT_ZONE, true, 12));
      log.atInfo().addKeyValue("times", DEFAULT_TIMES).addKeyValue("timezone", DEFAULT_ZONE).log("Default schedule created");
    }
  }

  @Transactional(readOnly = true)
  public boolean hasAnySchedule() {
    return schedules.count() > 0;
  }

  @Transactional(readOnly = true)
  public List<Schedule> enabledSchedules() {
    return schedules.findByEnabledTrue();
  }

  /** Closes requests that were never answered. */
  @Transactional
  public int timeOutStaleRequests(Instant now) {
    int closed = 0;
    for (ScheduleRun r : runs.findByStatus(RunStatus.REQUESTED)) {
      if (Duration.between(r.getRequestedAt(), now).compareTo(properties.getResponseTimeout()) > 0) {
        r.complete(RunStatus.TIMED_OUT, null, null, null, null, null, null, "No answer from job discovery. Is the job-discovery service running?");
        runs.save(r);
        closed++;
        log.atWarn().addKeyValue("runId", r.getId()).log("Run request timed out without an answer");
      }
    }
    return closed;
  }

  /** Decides whether the schedule has a slot to run now. */
  @Transactional
  public void evaluate(String scheduleId, Instant now) {
    Schedule s = schedules.findById(scheduleId).orElse(null);
    if (s == null || !s.isEnabled()) return;
    var latest = SlotCalculator.latestSlotAtOrBefore(now, s.zone(), s.times());
    if (latest.isEmpty()) return;
    Instant slot = latest.get();
    boolean beforeSchedule = !slot.isAfter(s.effectiveFrom());
    boolean tooOld = Duration.between(slot, now).compareTo(Duration.ofHours(s.getCatchUpHours())) > 0 && Duration.between(slot, now).compareTo(properties.getOnTimeWindow()) > 0;
    if (beforeSchedule || tooOld || runs.existsByScheduleIdAndSlotAt(s.getId(), slot)) return;

    TriggerType trigger = Duration.between(slot, now).compareTo(properties.getOnTimeWindow()) <= 0 ? TriggerType.SCHEDULED : TriggerType.CATCHUP;
    if (hasOpenRequest(s.getId(), now)) {
      runs.saveAndFlush(new ScheduleRun(s.getId(), slot, trigger, RunStatus.SKIPPED, CorrelationIds.newId(), "Skipped: the previous run was still in progress"));
      log.atWarn().addKeyValue("slot", slot).log("Slot skipped because the previous run is still in progress");
      return;
    }
    request(s, slot, trigger);
  }

  /** Records the answer of job discovery. @return false when the run is unknown (e.g. a manual run started elsewhere) */
  @Transactional
  public boolean onDiscoveryFinished(SchedulerMessaging.JobDiscoveryRunFinished event) {
    if (event.scheduleRunId() == null) return false;
    ScheduleRun r = runs.findById(event.scheduleRunId()).orElse(null);
    if (r == null) return false;
    RunStatus status;
    try {
      status = RunStatus.valueOf(event.status());
    } catch (RuntimeException e) {
      status = RunStatus.FAILED;
    }
    if (!status.isFinal()) status = RunStatus.FAILED;
    r.complete(status, event.discoveryRunId(), event.companiesOk(), event.companiesFailed(), event.jobsFetched(), event.jobsMatched(), event.jobsNew(), event.message());
    runs.save(r);
    log.atInfo().addKeyValue("runId", r.getId()).addKeyValue("status", status).addKeyValue("jobsNew", event.jobsNew()).log("Scheduled run finished");
    return true;
  }

  // ---- internals ---------------------------------------------------------------------------------------
  private ScheduleRun request(Schedule s, Instant slot, TriggerType trigger) {
    String correlationId = CorrelationIds.newId();
    ScheduleRun run = runs.saveAndFlush(new ScheduleRun(s.getId(), slot, trigger, RunStatus.REQUESTED, correlationId, null));
    outbox.enqueue(
        SchedulerMessaging.REQUESTED_EVENT,
        SchedulerMessaging.SCHEMA_VERSION,
        SchedulerMessaging.REQUESTED_KEY,
        correlationId,
        null,
        new SchedulerMessaging.JobDiscoveryRequested(run.getId(), trigger.name(), s.getUserId(), run.getRequestedAt()));
    log.atInfo().addKeyValue("runId", run.getId()).addKeyValue("trigger", trigger).addKeyValue("slot", slot).log("Job discovery requested");
    return run;
  }

  private boolean hasOpenRequest(String scheduleId, Instant now) {
    return runs.findByScheduleIdAndStatus(scheduleId, RunStatus.REQUESTED).stream().anyMatch(r -> Duration.between(r.getRequestedAt(), now).compareTo(properties.getResponseTimeout()) <= 0);
  }

  private ScheduleView view(Schedule s, Instant now) {
    Instant next = s.isEnabled() ? SlotCalculator.nextSlotAfter(now, s.zone(), s.times()).orElse(null) : null;
    return ScheduleView.of(s, next);
  }

  private Schedule find(String userId, String id) {
    return schedules.findByIdAndUserId(id, userId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SCHEDULE_NOT_FOUND", "No such schedule"));
  }

  static List<String> validateTimes(List<String> input) {
    List<String> errors = new java.util.ArrayList<>();
    java.util.TreeSet<LocalTime> sorted = new java.util.TreeSet<>();
    for (String t : input) {
      String v = t == null ? "" : t.strip();
      if (!HH_MM.matcher(v).matches()) {
        errors.add("runTimes: \"" + v + "\" is not a time like 09:00 (24-hour)");
        continue;
      }
      if (!sorted.add(LocalTime.parse(v))) errors.add("runTimes: " + v + " appears more than once");
    }
    if (!errors.isEmpty()) throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Request validation failed", errors);
    return sorted.stream().map(LocalTime::toString).toList();
  }

  static void validateZone(String zone) {
    try {
      ZoneId.of(zone.strip());
    } catch (java.time.DateTimeException e) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Request validation failed", List.of("timezone: \"" + zone + "\" is not a time-zone name such as Asia/Kolkata"));
    }
  }
}
