package com.jobautomation.userprofile.profile;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "employment")
public class Employment extends BaseEntity {

  @Entity
  @Table(name = "employment_bullet")
  public static class EmploymentBullet extends Bullet {
    protected EmploymentBullet() {}

    EmploymentBullet(String id, int position, String text) {
      super(id, position, text);
    }
  }

  @Column(name = "profile_id", nullable = false, length = 36)
  private String profileId;

  @Column(nullable = false, length = 200)
  private String company;

  @Column(nullable = false, length = 200)
  private String title;

  @Column(length = 200)
  private String location;

  @Column(name = "employment_type", length = 40)
  private String employmentType;

  @Column(name = "start_date", nullable = false)
  private LocalDate startDate;

  @Column(name = "end_date")
  private LocalDate endDate;

  @Column(name = "is_current", nullable = false)
  private boolean current;

  @Column(columnDefinition = "TEXT")
  private String summary;

  @Column(length = 500)
  private String technologies;

  @Column(name = "sort_order", nullable = false)
  private int sortOrder;

  @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
  @JoinColumn(name = "employment_id", nullable = false)
  @OrderBy("position ASC")
  private List<EmploymentBullet> bullets = new ArrayList<>();

  protected Employment() {}

  public Employment(String profileId, Dtos.EmploymentDto dto) {
    super(dto.id());
    this.profileId = profileId;
    fill(dto, true);
  }

  /** Normal edit: client-supplied bullet ids are only used to match existing bullets. */
  public void apply(Dtos.EmploymentDto dto) {
    fill(dto, false);
  }

  private void fill(Dtos.EmploymentDto dto, boolean trustBulletIds) {
    boolean isCurrent = Boolean.TRUE.equals(dto.current());
    List<String> errors = Rules.newErrors();
    Rules.dateRange(errors, "employment", dto.startDate(), dto.endDate());
    if (isCurrent && dto.endDate() != null) {
      errors.add("employment: a current position must not have an end date");
    }
    if (!isCurrent && dto.endDate() == null) {
      errors.add("employment: an end date is required unless this is the current position");
    }
    Rules.throwIfAny(errors);
    this.company = dto.company().strip();
    this.title = dto.title().strip();
    this.location = Rules.clean(dto.location());
    this.employmentType = Rules.clean(dto.employmentType());
    this.startDate = dto.startDate();
    this.endDate = dto.endDate();
    this.current = isCurrent;
    this.summary = Rules.clean(dto.summary());
    this.technologies = Rules.clean(dto.technologies());
    this.sortOrder = dto.sortOrder() != null ? dto.sortOrder() : 0;
    Bullets.merge(bullets, dto.bullets(), trustBulletIds, EmploymentBullet::new);
    touch();
  }

  public Dtos.EmploymentDto toDto() {
    return new Dtos.EmploymentDto(
        getId(),
        company,
        title,
        location,
        employmentType,
        startDate,
        endDate,
        current,
        summary,
        technologies,
        sortOrder,
        bullets.stream().map(Bullet::toDto).toList());
  }
}
