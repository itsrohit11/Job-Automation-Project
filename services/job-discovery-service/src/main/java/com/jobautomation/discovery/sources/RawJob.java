package com.jobautomation.discovery.sources;

import java.time.Instant;

/**
 * A job exactly as a board describes it, before any filtering. {@code descriptionText} is plain text (never HTML)
 * and may be null until the job is enriched. Everything in here is untrusted external text.
 */
public record RawJob(
    String externalId,
    String title,
    String location,
    String department,
    String employmentType,
    WorkMode workMode,
    String url,
    Instant updatedAt,
    Instant postedAt,
    String descriptionText) {

  public RawJob withDetails(String department, Instant postedAt, String descriptionText) {
    return new RawJob(
        externalId,
        title,
        location,
        department != null ? department : this.department,
        employmentType,
        workMode,
        url,
        updatedAt,
        postedAt != null ? postedAt : this.postedAt,
        descriptionText);
  }

  /** Workday lists "3 Locations" in the list and the real places only in the job's details. */
  public RawJob withLocation(String location, WorkMode workMode, String employmentType) {
    return new RawJob(externalId, title, location, department, employmentType != null ? employmentType : this.employmentType, workMode, url, updatedAt, postedAt, descriptionText);
  }
}
