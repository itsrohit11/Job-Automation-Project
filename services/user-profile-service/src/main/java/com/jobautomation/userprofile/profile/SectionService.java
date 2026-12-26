package com.jobautomation.userprofile.profile;

import com.jobautomation.common.web.ApiException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Create / read / update / delete for education, employment, projects, certifications and skills.
 * Every operation is scoped to the profile of the signed-in user, so one id can never reach another
 * user's data (a miss is reported as 404, not 403, so ids cannot be probed).
 */
@Service
@Transactional
public class SectionService {

  private static final Logger log = LoggerFactory.getLogger(SectionService.class);

  private final ProfileService profiles;
  private final Repositories.EducationRepository education;
  private final Repositories.EmploymentRepository employment;
  private final Repositories.ProjectRepository projects;
  private final Repositories.CertificationRepository certifications;
  private final Repositories.SkillRepository skills;

  public SectionService(
      ProfileService profiles,
      Repositories.EducationRepository education,
      Repositories.EmploymentRepository employment,
      Repositories.ProjectRepository projects,
      Repositories.CertificationRepository certifications,
      Repositories.SkillRepository skills) {
    this.profiles = profiles;
    this.education = education;
    this.employment = employment;
    this.projects = projects;
    this.certifications = certifications;
    this.skills = skills;
  }

  private String profileId(String userId) {
    return profiles.getOrCreate(userId).getId();
  }

  /** Matches no rows while nothing has been saved yet, so every list is simply empty. */
  private String profileIdForRead(String userId) {
    return profiles.findOrEmpty(userId).getId();
  }

  // ---- education ------------------------------------------------------------------------------

  @Transactional(readOnly = true)
  public List<Dtos.EducationDto> listEducation(String userId) {
    return education.findByProfileIdOrderBySortOrderAscStartDateDesc(profileIdForRead(userId)).stream().map(Education::toDto).toList();
  }

  public Dtos.EducationDto createEducation(String userId, Dtos.EducationDto dto) {
    Education saved = education.save(new Education(profileId(userId), withoutId(dto)));
    log.atInfo().addKeyValue("section", "education").addKeyValue("itemId", saved.getId()).log("Profile item created");
    return saved.toDto();
  }

  public Dtos.EducationDto updateEducation(String userId, String id, Dtos.EducationDto dto) {
    Education e = education.findByIdAndProfileId(id, profileId(userId)).orElseThrow(() -> Rules.notFound("education entry", id));
    e.apply(dto);
    return education.save(e).toDto();
  }

  public void deleteEducation(String userId, String id) {
    education.delete(education.findByIdAndProfileId(id, profileId(userId)).orElseThrow(() -> Rules.notFound("education entry", id)));
  }

  // ---- employment -----------------------------------------------------------------------------

  @Transactional(readOnly = true)
  public List<Dtos.EmploymentDto> listEmployment(String userId) {
    return employment.findByProfileIdOrderBySortOrderAscStartDateDesc(profileIdForRead(userId)).stream().map(Employment::toDto).toList();
  }

  public Dtos.EmploymentDto createEmployment(String userId, Dtos.EmploymentDto dto) {
    Employment saved = employment.save(new Employment(profileId(userId), withoutId(dto)));
    log.atInfo().addKeyValue("section", "employment").addKeyValue("itemId", saved.getId()).log("Profile item created");
    return saved.toDto();
  }

  public Dtos.EmploymentDto updateEmployment(String userId, String id, Dtos.EmploymentDto dto) {
    Employment e = employment.findByIdAndProfileId(id, profileId(userId)).orElseThrow(() -> Rules.notFound("employment entry", id));
    e.apply(dto);
    return employment.save(e).toDto();
  }

  public void deleteEmployment(String userId, String id) {
    employment.delete(employment.findByIdAndProfileId(id, profileId(userId)).orElseThrow(() -> Rules.notFound("employment entry", id)));
  }

  // ---- projects -------------------------------------------------------------------------------

  @Transactional(readOnly = true)
  public List<Dtos.ProjectDto> listProjects(String userId) {
    return projects.findByProfileIdOrderBySortOrderAscStartDateDesc(profileIdForRead(userId)).stream().map(Project::toDto).toList();
  }

  public Dtos.ProjectDto createProject(String userId, Dtos.ProjectDto dto) {
    Project saved = projects.save(new Project(profileId(userId), withoutId(dto)));
    log.atInfo().addKeyValue("section", "project").addKeyValue("itemId", saved.getId()).log("Profile item created");
    return saved.toDto();
  }

  public Dtos.ProjectDto updateProject(String userId, String id, Dtos.ProjectDto dto) {
    Project p = projects.findByIdAndProfileId(id, profileId(userId)).orElseThrow(() -> Rules.notFound("project", id));
    p.apply(dto);
    return projects.save(p).toDto();
  }

  public void deleteProject(String userId, String id) {
    projects.delete(projects.findByIdAndProfileId(id, profileId(userId)).orElseThrow(() -> Rules.notFound("project", id)));
  }

  // ---- certifications -------------------------------------------------------------------------

  @Transactional(readOnly = true)
  public List<Dtos.CertificationDto> listCertifications(String userId) {
    return certifications.findByProfileIdOrderBySortOrderAscIssueDateDesc(profileIdForRead(userId)).stream().map(Certification::toDto).toList();
  }

  public Dtos.CertificationDto createCertification(String userId, Dtos.CertificationDto dto) {
    Certification saved = certifications.save(new Certification(profileId(userId), withoutId(dto)));
    log.atInfo().addKeyValue("section", "certification").addKeyValue("itemId", saved.getId()).log("Profile item created");
    return saved.toDto();
  }

  public Dtos.CertificationDto updateCertification(String userId, String id, Dtos.CertificationDto dto) {
    Certification c = certifications.findByIdAndProfileId(id, profileId(userId)).orElseThrow(() -> Rules.notFound("certification", id));
    c.apply(dto);
    return certifications.save(c).toDto();
  }

  public void deleteCertification(String userId, String id) {
    certifications.delete(certifications.findByIdAndProfileId(id, profileId(userId)).orElseThrow(() -> Rules.notFound("certification", id)));
  }

  // ---- skills ---------------------------------------------------------------------------------

  @Transactional(readOnly = true)
  public List<Dtos.SkillDto> listSkills(String userId) {
    return skills.findByProfileIdOrderByCategoryAscNameAsc(profileIdForRead(userId)).stream().map(Skill::toDto).toList();
  }

  public Dtos.SkillDto createSkill(String userId, Dtos.SkillDto dto) {
    String profileId = profileId(userId);
    if (skills.existsByProfileIdAndNameIgnoreCase(profileId, dto.name().strip())) {
      throw duplicateSkill(dto.name());
    }
    Skill saved = skills.save(new Skill(profileId, withoutId(dto)));
    log.atInfo().addKeyValue("section", "skill").addKeyValue("itemId", saved.getId()).log("Profile item created");
    return saved.toDto();
  }

  public Dtos.SkillDto updateSkill(String userId, String id, Dtos.SkillDto dto) {
    String profileId = profileId(userId);
    Skill s = skills.findByIdAndProfileId(id, profileId).orElseThrow(() -> Rules.notFound("skill", id));
    if (skills.existsByProfileIdAndNameIgnoreCaseAndIdNot(profileId, dto.name().strip(), id)) {
      throw duplicateSkill(dto.name());
    }
    s.apply(dto);
    return skills.save(s).toDto();
  }

  public void deleteSkill(String userId, String id) {
    skills.delete(skills.findByIdAndProfileId(id, profileId(userId)).orElseThrow(() -> Rules.notFound("skill", id)));
  }

  private static ApiException duplicateSkill(String name) {
    return new ApiException(HttpStatus.CONFLICT, "DUPLICATE_SKILL", "You already have a skill called \"" + name.strip() + "\"");
  }

  // ---- ids are server-assigned on create -------------------------------------------------------

  private static Dtos.EducationDto withoutId(Dtos.EducationDto d) {
    return new Dtos.EducationDto(null, d.institution(), d.degree(), d.fieldOfStudy(), d.startDate(), d.endDate(), d.grade(), d.description(), d.sortOrder());
  }

  private static Dtos.EmploymentDto withoutId(Dtos.EmploymentDto d) {
    return new Dtos.EmploymentDto(
        null, d.company(), d.title(), d.location(), d.employmentType(), d.startDate(), d.endDate(), d.current(), d.summary(), d.technologies(), d.sortOrder(), withoutBulletIds(d.bullets()));
  }

  private static Dtos.ProjectDto withoutId(Dtos.ProjectDto d) {
    return new Dtos.ProjectDto(null, d.name(), d.role(), d.url(), d.startDate(), d.endDate(), d.summary(), d.technologies(), d.sortOrder(), withoutBulletIds(d.bullets()));
  }

  private static Dtos.CertificationDto withoutId(Dtos.CertificationDto d) {
    return new Dtos.CertificationDto(null, d.name(), d.issuer(), d.issueDate(), d.expiryDate(), d.credentialId(), d.credentialUrl(), d.sortOrder());
  }

  private static Dtos.SkillDto withoutId(Dtos.SkillDto d) {
    return new Dtos.SkillDto(null, d.name(), d.category(), d.proficiency(), d.yearsExperience());
  }

  private static List<Dtos.BulletDto> withoutBulletIds(List<Dtos.BulletDto> bullets) {
    return bullets == null ? List.of() : bullets.stream().map(b -> new Dtos.BulletDto(null, b.text())).toList();
  }
}
