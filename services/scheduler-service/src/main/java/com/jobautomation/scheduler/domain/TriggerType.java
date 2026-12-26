package com.jobautomation.scheduler.domain;

public enum TriggerType {
  MANUAL,
  SCHEDULED,
  /** A slot that was missed (laptop asleep or app stopped) and run afterwards. */
  CATCHUP
}
