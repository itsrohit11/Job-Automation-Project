package com.jobautomation.userprofile.resume;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** An immutable snapshot of the master resume at one point in time (never updated after creation). */
@Entity
@Table(name = "master_resume_version")
public class MasterResumeVersion {

  @Id
  @Column(length = 36, nullable = false)
  private String id;

  @Column(name = "user_id", nullable = false, length = 36)
  private String userId;

  @Column(name = "version_number", nullable = false)
  private int versionNumber;

  @Column(length = 200)
  private String label;

  @Column(name = "snapshot_json", nullable = false, columnDefinition = "LONGTEXT")
  private String snapshotJson;

  @Column(name = "content_sha256", nullable = false, length = 64)
  private String contentSha256;

  @Column(name = "source_file_name", length = 255)
  private String sourceFileName;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  protected MasterResumeVersion() {}

  public MasterResumeVersion(String userId, int versionNumber, String label, String snapshotJson, String contentSha256, String sourceFileName) {
    this.id = UUID.randomUUID().toString();
    this.userId = userId;
    this.versionNumber = versionNumber;
    this.label = label;
    this.snapshotJson = snapshotJson;
    this.contentSha256 = contentSha256;
    this.sourceFileName = sourceFileName;
    this.createdAt = Instant.now();
  }

  public String getId() {
    return id;
  }

  public int getVersionNumber() {
    return versionNumber;
  }

  public String getLabel() {
    return label;
  }

  public String getSnapshotJson() {
    return snapshotJson;
  }

  public String getContentSha256() {
    return contentSha256;
  }

  public String getSourceFileName() {
    return sourceFileName;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
