package com.jobautomation.userprofile.profile;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "profile")
public class Profile extends BaseEntity {

  @Column(name = "user_id", nullable = false, length = 36, unique = true)
  private String userId;

  @Column(name = "full_name", length = 200)
  private String fullName;

  @Column(length = 200)
  private String headline;

  @Column(length = 200)
  private String email;

  @Column(length = 40)
  private String phone;

  @Column(length = 100)
  private String city;

  @Column(length = 100)
  private String country;

  @Column(name = "linkedin_url", length = 300)
  private String linkedinUrl;

  @Column(name = "github_url", length = 300)
  private String githubUrl;

  @Column(name = "portfolio_url", length = 300)
  private String portfolioUrl;

  @Column(columnDefinition = "TEXT")
  private String summary;

  @Column(name = "notice_period_days")
  private Integer noticePeriodDays;

  protected Profile() {}

  public Profile(String userId) {
    super(null);
    this.userId = userId;
  }

  public void apply(Dtos.ProfileDto dto) {
    this.fullName = Rules.clean(dto.fullName());
    this.headline = Rules.clean(dto.headline());
    this.email = Rules.clean(dto.email());
    this.phone = Rules.clean(dto.phone());
    this.city = Rules.clean(dto.city());
    this.country = Rules.clean(dto.country());
    this.linkedinUrl = Rules.clean(dto.linkedinUrl());
    this.githubUrl = Rules.clean(dto.githubUrl());
    this.portfolioUrl = Rules.clean(dto.portfolioUrl());
    this.summary = Rules.clean(dto.summary());
    this.noticePeriodDays = dto.noticePeriodDays();
    touch();
  }

  public Dtos.ProfileDto toDto() {
    return new Dtos.ProfileDto(fullName, headline, email, phone, city, country, linkedinUrl, githubUrl, portfolioUrl, summary, noticePeriodDays);
  }

  public String getUserId() {
    return userId;
  }
}
