package com.jobautomation.userprofile.profile;

import jakarta.persistence.Column;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/** Id (UUID string), audit timestamps and optimistic-lock version shared by the profile entities. */
@MappedSuperclass
public abstract class BaseEntity {

  @Id
  @Column(length = 36, nullable = false)
  private String id;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  @Version private long version;

  protected BaseEntity() {}

  protected BaseEntity(String id) {
    this.id = id != null ? id : UUID.randomUUID().toString();
    this.createdAt = Instant.now();
    this.updatedAt = this.createdAt;
  }

  protected void touch() {
    this.updatedAt = Instant.now();
  }

  public String getId() {
    return id;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getUpdatedAt() {
    return updatedAt;
  }
}
