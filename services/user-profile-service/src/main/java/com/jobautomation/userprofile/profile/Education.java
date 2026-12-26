package com.jobautomation.userprofile.profile;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.List;

@Entity
@Table(name = "education")
public class Education extends BaseEntity {

  @Column(name = "profile_id", nullable = false, length = 36)
  private String profileId;

  @Column(nullable = false, length = 200)
  private String institution;

  @Column(nullable = false, length = 200)
  private String degree;

  @Column(name = "field_of_study", length = 200)
  private String fieldOfStudy;

  @Column(name = "start_date")
  private LocalDate startDate;

  @Column(name = "end_date")
  private LocalDate endDate;

  @Column(length = 60)
  private String grade;

  @Column(columnDefinition = "TEXT")
  private String description;

  @Column(name = "sort_order", nullable = false)
  private int sortOrder;

  protected Education() {}

  public Education(String profileId, Dtos.EducationDto dto) {
    super(dto.id());
    this.profileId = profileId;
    apply(dto);
  }

  public void apply(Dtos.EducationDto dto) {
    List<String> errors = Rules.newErrors();
    Rules.dateRange(errors, "education", dto.startDate(), dto.endDate());
    Rules.throwIfAny(errors);
    this.institution = dto.institution().strip();
    this.degree = dto.degree().strip();
    this.fieldOfStudy = Rules.clean(dto.fieldOfStudy());
    this.startDate = dto.startDate();
    this.endDate = dto.endDate();
    this.grade = Rules.clean(dto.grade());
    this.description = Rules.clean(dto.description());
    this.sortOrder = dto.sortOrder() != null ? dto.sortOrder() : 0;
    touch();
  }

  public Dtos.EducationDto toDto() {
    return new Dtos.EducationDto(getId(), institution, degree, fieldOfStudy, startDate, endDate, grade, description, sortOrder);
  }
}
