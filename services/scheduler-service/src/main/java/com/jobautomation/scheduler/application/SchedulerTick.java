package com.jobautomation.scheduler.application;

import com.jobautomation.scheduler.domain.Schedule;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Wakes up every 30 seconds and asks "is there a slot to run?". Because it works from the stored schedule and the
 * run history (not from an in-memory timer), a laptop that slept through 09:00 simply runs the missed slot at the
 * next tick after it wakes up (catch-up).
 */
@Component
public class SchedulerTick {

  private static final Logger log = LoggerFactory.getLogger(SchedulerTick.class);

  private final ScheduleService service;
  private final UserDirectory users;

  public SchedulerTick(ScheduleService service, UserDirectory users) {
    this.service = service;
    this.users = users;
  }

  @Scheduled(fixedDelayString = "${app.scheduler.tick-interval:30s}", initialDelayString = "${app.scheduler.initial-delay:10s}")
  public void tick() {
    try {
      if (!service.hasAnySchedule()) {
        users.primaryUserId().ifPresent(service::ensureDefault);
      }
      Instant now = Instant.now();
      service.timeOutStaleRequests(now);
      for (Schedule s : service.enabledSchedules()) {
        try {
          service.evaluate(s.getId(), now);
        } catch (DataIntegrityViolationException e) {
          log.atDebug().addKeyValue("scheduleId", s.getId()).log("Slot was already taken by another tick");
        }
      }
    } catch (RuntimeException e) {
      log.atError().setCause(e).log("Scheduler tick failed (will try again at the next tick)");
    }
  }
}
