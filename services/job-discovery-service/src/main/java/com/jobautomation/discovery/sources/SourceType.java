package com.jobautomation.discovery.sources;

/** Job-board products whose public JSON API an adapter can read. */
public enum SourceType {
  GREENHOUSE("Greenhouse"),
  LEVER("Lever"),
  LEVER_EU("Lever (EU)"),
  WORKDAY("Workday");

  private final String label;

  SourceType(String label) {
    this.label = label;
  }

  public String label() {
    return label;
  }
}
