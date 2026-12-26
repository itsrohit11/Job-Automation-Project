package com.jobautomation.discovery.domain;

public enum RunStatus {
  RUNNING,
  SUCCEEDED,
  /** Some companies could be read, some could not. */
  PARTIAL,
  FAILED,
  /** Nothing to do (no roles enabled, empty watchlist, or another run was already in progress). */
  SKIPPED
}
