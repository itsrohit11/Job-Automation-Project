package com.jobautomation.scheduler.domain;

public enum RunStatus {
  /** Asked job discovery to run; waiting for its answer. */
  REQUESTED,
  SUCCEEDED,
  PARTIAL,
  FAILED,
  /** Not run: nothing to do, or the previous run was still in progress. */
  SKIPPED,
  /** No answer from job discovery in time (service down?). */
  TIMED_OUT;

  public boolean isFinal() {
    return this != REQUESTED;
  }
}
