package com.jobautomation.discovery.sources;

public enum WorkMode {
  REMOTE,
  HYBRID,
  ONSITE,
  UNKNOWN;

  /** Best guess from free text such as "Remote - India" or "Hybrid (Mumbai)". */
  public static WorkMode fromText(String text) {
    if (text == null) return UNKNOWN;
    String t = text.toLowerCase(java.util.Locale.ROOT);
    if (t.contains("hybrid")) return HYBRID;
    if (t.contains("remote") || t.contains("work from home") || t.contains("anywhere")) return REMOTE;
    return UNKNOWN;
  }
}
