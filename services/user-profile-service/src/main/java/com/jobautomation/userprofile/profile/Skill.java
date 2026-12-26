package com.jobautomation.userprofile.profile;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;

@Entity
@Table(name = "skill")
public class Skill extends BaseEntity {

  @Column(name = "profile_id", nullable = false, length = 36)
  private String profileId;

  @Column(nullable = false, length = 100)
  private String name;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 30)
  private Dtos.SkillCategory category;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private Dtos.Proficiency proficiency;

  @Column(name = "years_experience", precision = 4, scale = 1)
  private BigDecimal yearsExperience;

  protected Skill() {}

  public Skill(String profileId, Dtos.SkillDto dto) {
    super(dto.id());
    this.profileId = profileId;
    apply(dto);
  }

  public void apply(Dtos.SkillDto dto) {
    this.name = dto.name().strip();
    this.category = dto.category();
    this.proficiency = dto.proficiency();
    this.yearsExperience = dto.yearsExperience();
    touch();
  }

  public Dtos.SkillDto toDto() {
    return new Dtos.SkillDto(getId(), name, category, proficiency, yearsExperience);
  }
}
