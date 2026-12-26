package com.jobautomation.scheduler.application;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Works out the planned run slots from "times of day in a time zone". Pure functions, no clock. */
public final class SlotCalculator {

  private SlotCalculator() {}

  /** The latest slot at or before {@code now}, looking back at most two days. */
  public static Optional<Instant> latestSlotAtOrBefore(Instant now, ZoneId zone, List<LocalTime> times) {
    return slotsAround(now, zone, times).stream().filter(s -> !s.isAfter(now)).max(Instant::compareTo);
  }

  /** The first slot after {@code now}. */
  public static Optional<Instant> nextSlotAfter(Instant now, ZoneId zone, List<LocalTime> times) {
    return slotsAround(now, zone, times).stream().filter(s -> s.isAfter(now)).min(Instant::compareTo);
  }

  /** All slots of the local days from two days before to two days after {@code now}. */
  private static List<Instant> slotsAround(Instant now, ZoneId zone, List<LocalTime> times) {
    LocalDate today = now.atZone(zone).toLocalDate();
    List<Instant> slots = new ArrayList<>();
    for (int d = -2; d <= 2; d++) {
      for (LocalTime t : times) {
        // ofLocal resolves a time that does not exist (spring forward) or occurs twice (fall back) in a defined way
        slots.add(ZonedDateTime.ofLocal(today.plusDays(d).atTime(t), zone, null).toInstant());
      }
    }
    return slots;
  }
}
