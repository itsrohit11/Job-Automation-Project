package com.jobautomation.scheduler.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;

class SlotCalculatorTest {

  private static final ZoneId IST = ZoneId.of("Asia/Kolkata"); // UTC+05:30, no daylight saving
  private static final List<LocalTime> TIMES = List.of(LocalTime.of(9, 0), LocalTime.of(18, 0));

  @Test
  void latestSlotIsTheMostRecentOneThatAlreadyPassed() {
    // 2026-11-04 10:15 IST = 04:45 UTC
    Instant now = Instant.parse("2026-11-04T04:45:00Z");
    assertThat(SlotCalculator.latestSlotAtOrBefore(now, IST, TIMES)).contains(Instant.parse("2026-11-04T03:30:00Z")); // 09:00 IST
  }

  @Test
  void beforeTheFirstSlotOfTheDayTheLatestOneIsYesterdaysLast() {
    Instant now = Instant.parse("2026-11-04T01:00:00Z"); // 06:30 IST
    assertThat(SlotCalculator.latestSlotAtOrBefore(now, IST, TIMES)).contains(Instant.parse("2026-11-03T12:30:00Z")); // 18:00 IST the day before
  }

  @Test
  void aSlotExactlyNowCounts() {
    Instant now = Instant.parse("2026-11-04T03:30:00Z");
    assertThat(SlotCalculator.latestSlotAtOrBefore(now, IST, TIMES)).contains(now);
  }

  @Test
  void nextSlotIsTheFirstOneAfterNow() {
    assertThat(SlotCalculator.nextSlotAfter(Instant.parse("2026-11-04T04:45:00Z"), IST, TIMES)).contains(Instant.parse("2026-11-04T12:30:00Z"));
    assertThat(SlotCalculator.nextSlotAfter(Instant.parse("2026-11-04T13:00:00Z"), IST, TIMES)).contains(Instant.parse("2026-11-05T03:30:00Z"));
  }

  @Test
  void noTimesMeansNoSlots() {
    assertThat(SlotCalculator.latestSlotAtOrBefore(Instant.now(), IST, List.of())).isEmpty();
    assertThat(SlotCalculator.nextSlotAfter(Instant.now(), IST, List.of())).isEmpty();
  }

  @Test
  void theLocalDayDecidesWhichDateASlotBelongsTo() {
    // 23:30 UTC on 3 Nov is already 05:00 IST on 4 Nov: the latest slot is still 18:00 IST on 3 Nov
    Instant now = Instant.parse("2026-11-03T23:30:00Z");
    assertThat(SlotCalculator.latestSlotAtOrBefore(now, IST, TIMES)).contains(Instant.parse("2026-11-03T12:30:00Z"));
  }

  @Test
  void daylightSavingDoesNotBreakTheCalculation() {
    ZoneId ny = ZoneId.of("America/New_York");
    List<LocalTime> nine = List.of(LocalTime.of(9, 0));
    // US clocks went back on 1 Nov 2026: 09:00 EST (UTC-5) on 2 Nov is 14:00 UTC; 09:00 EDT (UTC-4) on 31 Oct is 13:00 UTC
    assertThat(SlotCalculator.latestSlotAtOrBefore(Instant.parse("2026-11-02T15:00:00Z"), ny, nine)).contains(Instant.parse("2026-11-02T14:00:00Z"));
    assertThat(SlotCalculator.latestSlotAtOrBefore(Instant.parse("2026-10-31T14:00:00Z"), ny, nine)).contains(Instant.parse("2026-10-31T13:00:00Z"));
  }
}
