package com.jobautomation.discovery.domain;

import com.jobautomation.discovery.sources.WorkMode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;

/** One distinct job (see the fingerprint rule in V1__init.sql). All text comes from outside and is untrusted. */
@Entity
@Table(name = "job")
public class Job extends BaseEntity {

  @Column(name = "user_id", length = 36, nullable = false)
  private String userId;

  @Column(length = 64, nullable = false)
  private String fingerprint;

  @Column(name = "company_id", length = 36)
  private String companyId;

  @Column(name = "company_name", length = 200, nullable = false)
  private String companyName;

  @Column(length = 300, nullable = false)
  private String title;

  @Column(name = "location_text", length = 300)
  private String locationText;

  @Enumerated(EnumType.STRING)
  @Column(name = "work_mode", length = 10, nullable = false)
  private WorkMode workMode = WorkMode.UNKNOWN;

  @Column(length = 200)
  private String department;

  @Column(name = "employment_type", length = 60)
  private String employmentType;

  @Column(name = "description_text", columnDefinition = "MEDIUMTEXT")
  private String descriptionText;

  @Column(name = "apply_url", length = 1000, nullable = false)
  private String applyUrl;

  @Column(name = "posted_at")
  private Instant postedAt;

  @Column(name = "first_seen_at", nullable = false)
  private Instant firstSeenAt;

  @Column(name = "last_seen_at", nullable = false)
  private Instant lastSeenAt;

  @Enumerated(EnumType.STRING)
  @Column(length = 10, nullable = false)
  private JobStatus status = JobStatus.ACTIVE;

  @Column(name = "closed_at")
  private Instant closedAt;

  @Column(name = "first_run_id", length = 36)
  private String firstRunId;

  @Column(name = "matched_role", length = 150)
  private String matchedRole;

  @Column(name = "matched_skills", length = 500)
  private String matchedSkills;

  protected Job() {}

  public Job(String userId, String fingerprint, String companyId, String companyName, String title, String firstRunId) {
    super(null);
    this.userId = userId;
    this.fingerprint = fingerprint;
    this.companyId = companyId;
    this.companyName = companyName;
    this.title = title;
    this.firstRunId = firstRunId;
    this.firstSeenAt = Instant.now();
    this.lastSeenAt = this.firstSeenAt;
    this.applyUrl = "";
  }

  /** Copies what the board says now. @return true when something a person would notice changed */
  public boolean refresh(String location, WorkMode workMode, String department, String employmentType, String description, String applyUrl, Instant postedAt, String matchedRole, String matchedSkills) {
    boolean changed =
        !java.util.Objects.equals(this.descriptionText, description)
            || !java.util.Objects.equals(this.applyUrl, applyUrl)
            || !java.util.Objects.equals(this.postedAt, postedAt)
            || status == JobStatus.CLOSED;
    this.locationText = location;
    this.workMode = workMode;
    this.department = department;
    this.employmentType = employmentType;
    this.descriptionText = description;
    this.applyUrl = applyUrl;
    this.postedAt = postedAt;
    this.matchedRole = matchedRole;
    this.matchedSkills = matchedSkills;
    seen();
    return changed;
  }

  /** The job is still on the board. Reopens a job that had been closed. */
  public void seen() {
    this.lastSeenAt = Instant.now();
    this.status = JobStatus.ACTIVE;
    this.closedAt = null;
    touch();
  }

  public void close() {
    this.status = JobStatus.CLOSED;
    this.closedAt = Instant.now();
    touch();
  }

  public String getUserId() { return userId; }
  public String getFingerprint() { return fingerprint; }
  public String getCompanyId() { return companyId; }
  public String getCompanyName() { return companyName; }
  public String getTitle() { return title; }
  public String getLocationText() { return locationText; }
  public WorkMode getWorkMode() { return workMode; }
  public String getDepartment() { return department; }
  public String getEmploymentType() { return employmentType; }
  public String getDescriptionText() { return descriptionText; }
  public String getApplyUrl() { return applyUrl; }
  public Instant getPostedAt() { return postedAt; }
  public Instant getFirstSeenAt() { return firstSeenAt; }
  public Instant getLastSeenAt() { return lastSeenAt; }
  public JobStatus getStatus() { return status; }
  public Instant getClosedAt() { return closedAt; }
  public String getFirstRunId() { return firstRunId; }
  public String getMatchedRole() { return matchedRole; }
  public String getMatchedSkills() { return matchedSkills; }
}
