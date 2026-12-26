package com.jobautomation.userprofile.preferences;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

/** One entry of a list-valued preference (a location, an excluded company, ...). */
@Entity
@Table(name = "preference_item")
public class PreferenceItem {

  public enum Type {
    LOCATION,
    WORK_MODE,
    REQUIRED_SKILL,
    OPTIONAL_SKILL,
    COMPANY_SIZE,
    COMPANY_TYPE,
    INDUSTRY,
    EMPLOYMENT_TYPE,
    EXCLUDED_COMPANY,
    EXCLUDED_TITLE,
    EXCLUDED_KEYWORD
  }

  @Id
  @Column(length = 36, nullable = false)
  private String id;

  @Enumerated(EnumType.STRING)
  @Column(name = "item_type", nullable = false, length = 30)
  private Type type;

  @Column(name = "item_value", nullable = false, length = 150)
  private String value;

  protected PreferenceItem() {}

  public PreferenceItem(Type type, String value) {
    this.id = UUID.randomUUID().toString();
    this.type = type;
    this.value = value;
  }

  public Type getType() {
    return type;
  }

  public String getValue() {
    return value;
  }
}
