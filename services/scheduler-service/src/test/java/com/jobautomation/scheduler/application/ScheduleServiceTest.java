package com.jobautomation.scheduler.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jobautomation.common.messaging.OutboxService;
import com.jobautomation.common.web.ApiException;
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
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ScheduleServiceTest {

  private final ScheduleRepository schedules = mock(ScheduleRepository.class);
  private final ScheduleRunRepository runs = mock(ScheduleRunRepository.class);
  private final OutboxService outbox = mock(OutboxService.class);
  private final SchedulerProperties props = new SchedulerProperties();
  private final ScheduleService service = new ScheduleService(schedules, runs, outbox, props);

  /** 09:00 and 18:00 IST, created long ago. */
  private Schedule schedule() {
    var s = new Schedule("u1", "Daily job discovery", "09:00,18:00", "Asia/Kolkata", true, 12);
    s.update("09:00,18:00", "Asia/Kolkata", true, 12);
    when(schedules.findById(s.getId())).thenReturn(Optional.of(s));
    when(runs.saveAndFlush(any(ScheduleRun.class))).thenAnswer(i -> i.getArgument(0));
    return s;
  }

  /** The schedule counts as "in effect" from its last change, so tests start well after it. */
  private static Instant after(Schedule s, Duration d) {
    return s.getUpdatedAt().plus(d);
  }

  @Test
  void aSlotJustReachedIsRequestedAsScheduledAndAnEventIsQueued() {
    var s = schedule();
    Instant now = Instant.now().plus(Duration.ofDays(1)); // tomorrow: some slot has certainly passed since the schedule began
    Instant slot = SlotCalculator.latestSlotAtOrBefore(now, s.zone(), s.times()).orElseThrow();
    Instant exactlyOnSlot = slot.plusSeconds(20);

    service.evaluate(s.getId(), exactlyOnSlot);

    var saved = ArgumentCaptor.forClass(ScheduleRun.class);
    verify(runs).saveAndFlush(saved.capture());
    assertThat(saved.getValue().getTriggerType()).isEqualTo(TriggerType.SCHEDULED);
    assertThat(saved.getValue().getStatus()).isEqualTo(RunStatus.REQUESTED);
    assertThat(saved.getValue().getSlotAt()).isEqualTo(slot);
    var payload = ArgumentCaptor.forClass(SchedulerMessaging.JobDiscoveryRequested.class);
    verify(outbox).enqueue(eq("JobDiscoveryRequested"), eq(1), eq("job.discovery.requested"), anyString(), any(), payload.capture());
    assertThat(payload.getValue().userId()).isEqualTo("u1");
    assertThat(payload.getValue().trigger()).isEqualTo("SCHEDULED");
  }

  @Test
  void aMissedSlotIsCaughtUpWithinTheWindowAndMarkedAsCatchUp() {
    var s = schedule();
    Instant slot = SlotCalculator.latestSlotAtOrBefore(Instant.now().plus(Duration.ofDays(1)), s.zone(), s.times()).orElseThrow();
    service.evaluate(s.getId(), slot.plus(Duration.ofHours(3)));

    var saved = ArgumentCaptor.forClass(ScheduleRun.class);
    verify(runs).saveAndFlush(saved.capture());
    assertThat(saved.getValue().getTriggerType()).isEqualTo(TriggerType.CATCHUP);
  }

  @Test
  void aSlotMissedForLongerThanTheCatchUpWindowIsNotRun() {
    var s = schedule();
    // One slot a day: with two, 13 hours after 09:00 is already past 18:00, which is then rightly run (failed between 09:00 and 18:00 IST).
    s.update("09:00", "Asia/Kolkata", true, 12);
    Instant slot = SlotCalculator.latestSlotAtOrBefore(Instant.now().plus(Duration.ofDays(1)), s.zone(), s.times()).orElseThrow();
    service.evaluate(s.getId(), slot.plus(Duration.ofHours(13)));
    verify(runs, never()).saveAndFlush(any());
    verify(outbox, never()).enqueue(anyString(), org.mockito.ArgumentMatchers.anyInt(), anyString(), any(), any(), any());
  }

  @Test
  void aSlotAlreadyRecordedIsNeverRunTwice() {
    var s = schedule();
    Instant slot = SlotCalculator.latestSlotAtOrBefore(Instant.now().plus(Duration.ofDays(1)), s.zone(), s.times()).orElseThrow();
    when(runs.existsByScheduleIdAndSlotAt(s.getId(), slot)).thenReturn(true);
    service.evaluate(s.getId(), slot.plusSeconds(30));
    verify(runs, never()).saveAndFlush(any());
  }

  @Test
  void slotsBeforeTheScheduleWasCreatedOrChangedNeverRunRetroactively() {
    var s = schedule();
    // "now" is a moment after the schedule was edited, but the latest slot lies before that edit
    Instant now = after(s, Duration.ofSeconds(5));
    var latest = SlotCalculator.latestSlotAtOrBefore(now, s.zone(), s.times()).orElseThrow();
    assertThat(latest).isBeforeOrEqualTo(s.getUpdatedAt()); // precondition of this scenario (a slot more than 5 s before the edit)
    service.evaluate(s.getId(), now);
    verify(runs, never()).saveAndFlush(any());
  }

  @Test
  void aSlotIsSkippedWhileThePreviousRunIsStillInProgress() {
    var s = schedule();
    Instant slot = SlotCalculator.latestSlotAtOrBefore(Instant.now().plus(Duration.ofDays(1)), s.zone(), s.times()).orElseThrow();
    Instant now = slot.plusSeconds(30);
    var open = mock(ScheduleRun.class);
    when(open.getRequestedAt()).thenReturn(now.minusSeconds(120)); // asked two minutes ago, no answer yet
    when(runs.findByScheduleIdAndStatus(s.getId(), RunStatus.REQUESTED)).thenReturn(List.of(open));

    service.evaluate(s.getId(), now);

    var saved = ArgumentCaptor.forClass(ScheduleRun.class);
    verify(runs).saveAndFlush(saved.capture());
    assertThat(saved.getValue().getStatus()).isEqualTo(RunStatus.SKIPPED);
    verify(outbox, never()).enqueue(anyString(), org.mockito.ArgumentMatchers.anyInt(), anyString(), any(), any(), any());
  }

  @Test
  void aRequestThatNeverGotAnAnswerIsClosedAsTimedOutSoItStopsBlocking() {
    var stale = new ScheduleRun("s", null, TriggerType.SCHEDULED, RunStatus.REQUESTED, "c", null);
    when(runs.findByStatus(RunStatus.REQUESTED)).thenReturn(List.of(stale));
    assertThat(service.timeOutStaleRequests(stale.getRequestedAt().plus(Duration.ofMinutes(46)))).isEqualTo(1);
    assertThat(stale.getStatus()).isEqualTo(RunStatus.TIMED_OUT);
    when(runs.findByStatus(RunStatus.REQUESTED)).thenReturn(List.of()); // the database no longer lists it as REQUESTED
    assertThat(service.timeOutStaleRequests(stale.getRequestedAt().plus(Duration.ofMinutes(47)))).isEqualTo(0);
  }

  @Test
  void aFinishedEventUpdatesTheRunAndAnUnknownRunIsIgnored() {
    var run = new ScheduleRun("s", null, TriggerType.MANUAL, RunStatus.REQUESTED, "c", null);
    when(runs.findById(run.getId())).thenReturn(Optional.of(run));
    var event = new SchedulerMessaging.JobDiscoveryRunFinished(run.getId(), "d1", "PARTIAL", 3, 2, 1, 900, 40, 7, "1 of 3 companies could not be read");

    assertThat(service.onDiscoveryFinished(event)).isTrue();
    assertThat(run.getStatus()).isEqualTo(RunStatus.PARTIAL);
    assertThat(run.getJobsNew()).isEqualTo(7);
    assertThat(run.getDiscoveryRunId()).isEqualTo("d1");

    assertThat(service.onDiscoveryFinished(new SchedulerMessaging.JobDiscoveryRunFinished("unknown", "d", "SUCCEEDED", 0, 0, 0, 0, 0, 0, null))).isFalse();
    assertThat(service.onDiscoveryFinished(new SchedulerMessaging.JobDiscoveryRunFinished(null, "d", "SUCCEEDED", 0, 0, 0, 0, 0, 0, null))).isFalse();
  }

  @Test
  void anUnknownStatusInAnEventIsRecordedAsFailedNeverAsStillRunning() {
    var run = new ScheduleRun("s", null, TriggerType.MANUAL, RunStatus.REQUESTED, "c", null);
    when(runs.findById(run.getId())).thenReturn(Optional.of(run));
    service.onDiscoveryFinished(new SchedulerMessaging.JobDiscoveryRunFinished(run.getId(), "d", "REQUESTED", 0, 0, 0, 0, 0, 0, null));
    assertThat(run.getStatus()).isEqualTo(RunStatus.FAILED);
  }

  @Test
  void timesAreValidatedSortedAndDeduplicated() {
    assertThat(ScheduleService.validateTimes(List.of("18:00", "09:00", " 07:30 "))).containsExactly("07:30", "09:00", "18:00");
    for (List<String> bad : List.of(List.of("9:00"), List.of("25:00"), List.of("09:60"), List.of("noon"), List.of("09:00", "09:00"))) {
      assertThatThrownBy(() -> ScheduleService.validateTimes(bad)).isInstanceOf(ApiException.class);
    }
  }

  @Test
  void timeZonesMustBeRealNames() {
    ScheduleService.validateZone("Asia/Kolkata");
    ScheduleService.validateZone("America/New_York");
    assertThatThrownBy(() -> ScheduleService.validateZone("IST")).isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> ScheduleService.validateZone("Mars/Olympus")).isInstanceOf(ApiException.class);
  }
}
