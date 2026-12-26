package com.jobautomation.analysis.domain;

public enum AnalysisStatus {
  /** Waiting for the worker (new, or waiting for a retry / for the budget). */
  PENDING,
  /** Finished; score and result are available. */
  DONE,
  /** Gave up (permanent error or too many attempts). Can be re-queued by hand. */
  FAILED
}
