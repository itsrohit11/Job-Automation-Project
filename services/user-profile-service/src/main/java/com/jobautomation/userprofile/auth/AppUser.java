package com.jobautomation.userprofile.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "app_user")
public class AppUser {

  public static final String ROLE_ADMIN = "ADMIN";

  @Id
  @Column(length = 36, nullable = false)
  private String id;

  @Column(nullable = false, length = 100, unique = true)
  private String username;

  @Column(name = "password_hash", nullable = false, length = 100)
  private String passwordHash;

  @Column(nullable = false, length = 30)
  private String role;

  @Column(nullable = false)
  private boolean enabled = true;

  @Column(name = "failed_attempts", nullable = false)
  private int failedAttempts;

  @Column(name = "locked_until")
  private Instant lockedUntil;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  @Version private long version;

  protected AppUser() {}

  public AppUser(String username, String passwordHash, String role) {
    this.id = UUID.randomUUID().toString();
    this.username = username;
    this.passwordHash = passwordHash;
    this.role = role;
    this.createdAt = Instant.now();
    this.updatedAt = this.createdAt;
  }

  public boolean isLocked(Instant now) {
    return lockedUntil != null && lockedUntil.isAfter(now);
  }

  /** Counts a failed login; locks the account once {@code maxAttempts} is reached and restarts the count. */
  public void registerFailure(int maxAttempts, Duration lockDuration, Instant now) {
    failedAttempts++;
    if (failedAttempts >= maxAttempts) {
      lockedUntil = now.plus(lockDuration);
      failedAttempts = 0;
    }
    updatedAt = now;
  }

  public void registerSuccess(Instant now) {
    failedAttempts = 0;
    lockedUntil = null;
    updatedAt = now;
  }

  public String getId() {
    return id;
  }

  public String getUsername() {
    return username;
  }

  public String getPasswordHash() {
    return passwordHash;
  }

  public String getRole() {
    return role;
  }

  public boolean isEnabled() {
    return enabled;
  }

  public int getFailedAttempts() {
    return failedAttempts;
  }

  public Instant getLockedUntil() {
    return lockedUntil;
  }
}
