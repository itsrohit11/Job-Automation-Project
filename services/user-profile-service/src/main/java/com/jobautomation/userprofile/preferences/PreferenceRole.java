package com.jobautomation.userprofile.preferences;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "preference_role")
public class PreferenceRole {

  @Id
  @Column(length = 36, nullable = false)
  private String id;

  @Column(nullable = false, length = 100)
  private String category;

  @Column(nullable = false, length = 150)
  private String title;

  @Column(nullable = false)
  private boolean enabled;

  protected PreferenceRole() {}

  public PreferenceRole(String category, String title, boolean enabled) {
    this.id = UUID.randomUUID().toString();
    this.category = category;
    this.title = title;
    this.enabled = enabled;
  }

  public void update(String category, boolean enabled) {
    this.category = category;
    this.enabled = enabled;
  }

  public String getCategory() {
    return category;
  }

  public String getTitle() {
    return title;
  }

  public boolean isEnabled() {
    return enabled;
  }
}
