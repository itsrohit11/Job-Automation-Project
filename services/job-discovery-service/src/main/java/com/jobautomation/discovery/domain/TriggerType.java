package com.jobautomation.discovery.domain;

public enum TriggerType {
  MANUAL,
  SCHEDULED,
  /** A scheduled slot that was missed (laptop asleep) and run afterwards. */
  CATCHUP
}
