package com.jobautomation.userprofile.preferences;

import com.jobautomation.userprofile.profile.BaseEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "job_preference")
public class JobPreference extends BaseEntity {

  @Column(name = "user_id", nullable = false, length = 36, unique = true)
  private String userId;

  @Column(name = "min_salary", precision = 14, scale = 2)
  private BigDecimal minSalary;

  @Column(name = "max_salary", precision = 14, scale = 2)
  private BigDecimal maxSalary;

  @Column(name = "salary_currency", nullable = false, length = 3)
  private String salaryCurrency = "INR";

  @Column(name = "min_experience_years", precision = 4, scale = 1)
  private BigDecimal minExperienceYears;

  @Column(name = "max_experience_years", precision = 4, scale = 1)
  private BigDecimal maxExperienceYears;

  @Column(name = "posted_within_days")
  private Integer postedWithinDays;

  @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
  @JoinColumn(name = "preference_id", nullable = false)
  private List<PreferenceRole> roles = new ArrayList<>();

  @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
  @JoinColumn(name = "preference_id", nullable = false)
  private List<PreferenceItem> items = new ArrayList<>();

  protected JobPreference() {}

  public JobPreference(String userId) {
    super(null);
    this.userId = userId;
  }

  public void setScalars(BigDecimal minSalary, BigDecimal maxSalary, String currency, BigDecimal minExp, BigDecimal maxExp, Integer postedWithinDays) {
    this.minSalary = minSalary;
    this.maxSalary = maxSalary;
    this.salaryCurrency = currency != null ? currency : "INR";
    this.minExperienceYears = minExp;
    this.maxExperienceYears = maxExp;
    this.postedWithinDays = postedWithinDays;
    touch();
  }

  public String getUserId() {
    return userId;
  }

  public BigDecimal getMinSalary() {
    return minSalary;
  }

  public BigDecimal getMaxSalary() {
    return maxSalary;
  }

  public String getSalaryCurrency() {
    return salaryCurrency;
  }

  public BigDecimal getMinExperienceYears() {
    return minExperienceYears;
  }

  public BigDecimal getMaxExperienceYears() {
    return maxExperienceYears;
  }

  public Integer getPostedWithinDays() {
    return postedWithinDays;
  }

  public List<PreferenceRole> getRoles() {
    return roles;
  }

  public List<PreferenceItem> getItems() {
    return items;
  }
}
