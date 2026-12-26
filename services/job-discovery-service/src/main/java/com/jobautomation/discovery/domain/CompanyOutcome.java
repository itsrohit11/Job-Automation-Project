package com.jobautomation.discovery.domain;

import com.jobautomation.discovery.matching.Rejection;
import java.util.EnumMap;
import java.util.Map;

/** What happened when one company's board was checked in a run. */
public record CompanyOutcome(
    boolean ok,
    int fetched,
    int matched,
    int newJobs,
    int updatedJobs,
    int closedJobs,
    Map<Rejection, Integer> rejected,
    String error) {

  public static CompanyOutcome failed(String error) {
    return new CompanyOutcome(false, 0, 0, 0, 0, 0, new EnumMap<>(Rejection.class), error);
  }
}
