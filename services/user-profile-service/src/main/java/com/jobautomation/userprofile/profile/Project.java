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
@Table(name = "project")
public class Project extends BaseEntity {

  @Entity
  @Table(name = "project_bullet")
  public static class ProjectBullet extends Bullet {
    protected ProjectBullet() {}

    ProjectBullet(String id, int position, String text) {
      super(id, position, text);
    }
  }

  @Column(name = "profile_id", nullable = false, length = 36)
  private String profileId;

  @Column(nullable = false, length = 200)
  private String name;

  @Column(length = 200)
  private String role;

  @Column(length = 300)
  private String url;

  @Column(name = "start_date")
  private LocalDate startDate;

  @Column(name = "end_date")
  private LocalDate endDate;

  @Column(columnDefinition = "TEXT")
  private String summary;

  @Column(length = 500)
  private String technologies;

  @Column(name = "sort_order", nullable = false)
  private int sortOrder;

  @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
  @JoinColumn(name = "project_id", nullable = false)
  @OrderBy("position ASC")
  private List<ProjectBullet> bullets = new ArrayList<>();

  protected Project() {}

  public Project(String profileId, Dtos.ProjectDto dto) {
    super(dto.id());
    this.profileId = profileId;
    fill(dto, true);
  }

  /** Normal edit: client-supplied bullet ids are only used to match existing bullets. */
  public void apply(Dtos.ProjectDto dto) {
    fill(dto, false);
  }

  private void fill(Dtos.ProjectDto dto, boolean trustBulletIds) {
    List<String> errors = Rules.newErrors();
    Rules.dateRange(errors, "project", dto.startDate(), dto.endDate());
    Rules.throwIfAny(errors);
    this.name = dto.name().strip();
    this.role = Rules.clean(dto.role());
    this.url = Rules.clean(dto.url());
    this.startDate = dto.startDate();
    this.endDate = dto.endDate();
    this.summary = Rules.clean(dto.summary());
    this.technologies = Rules.clean(dto.technologies());
    this.sortOrder = dto.sortOrder() != null ? dto.sortOrder() : 0;
    Bullets.merge(bullets, dto.bullets(), trustBulletIds, ProjectBullet::new);
    touch();
  }

  public Dtos.ProjectDto toDto() {
    return new Dtos.ProjectDto(
        getId(), name, role, url, startDate, endDate, summary, technologies, sortOrder, bullets.stream().map(Bullet::toDto).toList());
  }
}
