package com.jobautomation.userprofile.profile;

import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** REST API for the profile and its sections. The signed-in user is taken from the token, never from the URL. */
@RestController
@RequestMapping("/api/v1/profile")
public class ProfileController {

  private final ProfileService profiles;
  private final SectionService sections;

  public ProfileController(ProfileService profiles, SectionService sections) {
    this.profiles = profiles;
    this.sections = sections;
  }

  @GetMapping
  public Dtos.ProfileDto get(@AuthenticationPrincipal Jwt jwt) {
    return profiles.get(jwt.getSubject());
  }

  @PutMapping
  public Dtos.ProfileDto update(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Dtos.ProfileDto dto) {
    return profiles.update(jwt.getSubject(), dto);
  }

  // ---- education ------------------------------------------------------------------------------
  @GetMapping("/education")
  public List<Dtos.EducationDto> listEducation(@AuthenticationPrincipal Jwt jwt) {
    return sections.listEducation(jwt.getSubject());
  }

  @PostMapping("/education")
  @ResponseStatus(HttpStatus.CREATED)
  public Dtos.EducationDto createEducation(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Dtos.EducationDto dto) {
    return sections.createEducation(jwt.getSubject(), dto);
  }

  @PutMapping("/education/{id}")
  public Dtos.EducationDto updateEducation(@AuthenticationPrincipal Jwt jwt, @PathVariable String id, @Valid @RequestBody Dtos.EducationDto dto) {
    return sections.updateEducation(jwt.getSubject(), id, dto);
  }

  @DeleteMapping("/education/{id}")
  public ResponseEntity<Void> deleteEducation(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
    sections.deleteEducation(jwt.getSubject(), id);
    return ResponseEntity.noContent().build();
  }

  // ---- employment -----------------------------------------------------------------------------
  @GetMapping("/employment")
  public List<Dtos.EmploymentDto> listEmployment(@AuthenticationPrincipal Jwt jwt) {
    return sections.listEmployment(jwt.getSubject());
  }

  @PostMapping("/employment")
  @ResponseStatus(HttpStatus.CREATED)
  public Dtos.EmploymentDto createEmployment(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Dtos.EmploymentDto dto) {
    return sections.createEmployment(jwt.getSubject(), dto);
  }

  @PutMapping("/employment/{id}")
  public Dtos.EmploymentDto updateEmployment(@AuthenticationPrincipal Jwt jwt, @PathVariable String id, @Valid @RequestBody Dtos.EmploymentDto dto) {
    return sections.updateEmployment(jwt.getSubject(), id, dto);
  }

  @DeleteMapping("/employment/{id}")
  public ResponseEntity<Void> deleteEmployment(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
    sections.deleteEmployment(jwt.getSubject(), id);
    return ResponseEntity.noContent().build();
  }

  // ---- projects -------------------------------------------------------------------------------
  @GetMapping("/projects")
  public List<Dtos.ProjectDto> listProjects(@AuthenticationPrincipal Jwt jwt) {
    return sections.listProjects(jwt.getSubject());
  }

  @PostMapping("/projects")
  @ResponseStatus(HttpStatus.CREATED)
  public Dtos.ProjectDto createProject(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Dtos.ProjectDto dto) {
    return sections.createProject(jwt.getSubject(), dto);
  }

  @PutMapping("/projects/{id}")
  public Dtos.ProjectDto updateProject(@AuthenticationPrincipal Jwt jwt, @PathVariable String id, @Valid @RequestBody Dtos.ProjectDto dto) {
    return sections.updateProject(jwt.getSubject(), id, dto);
  }

  @DeleteMapping("/projects/{id}")
  public ResponseEntity<Void> deleteProject(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
    sections.deleteProject(jwt.getSubject(), id);
    return ResponseEntity.noContent().build();
  }

  // ---- certifications -------------------------------------------------------------------------
  @GetMapping("/certifications")
  public List<Dtos.CertificationDto> listCertifications(@AuthenticationPrincipal Jwt jwt) {
    return sections.listCertifications(jwt.getSubject());
  }

  @PostMapping("/certifications")
  @ResponseStatus(HttpStatus.CREATED)
  public Dtos.CertificationDto createCertification(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Dtos.CertificationDto dto) {
    return sections.createCertification(jwt.getSubject(), dto);
  }

  @PutMapping("/certifications/{id}")
  public Dtos.CertificationDto updateCertification(@AuthenticationPrincipal Jwt jwt, @PathVariable String id, @Valid @RequestBody Dtos.CertificationDto dto) {
    return sections.updateCertification(jwt.getSubject(), id, dto);
  }

  @DeleteMapping("/certifications/{id}")
  public ResponseEntity<Void> deleteCertification(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
    sections.deleteCertification(jwt.getSubject(), id);
    return ResponseEntity.noContent().build();
  }

  // ---- skills ---------------------------------------------------------------------------------
  @GetMapping("/skills")
  public List<Dtos.SkillDto> listSkills(@AuthenticationPrincipal Jwt jwt) {
    return sections.listSkills(jwt.getSubject());
  }

  @PostMapping("/skills")
  @ResponseStatus(HttpStatus.CREATED)
  public Dtos.SkillDto createSkill(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Dtos.SkillDto dto) {
    return sections.createSkill(jwt.getSubject(), dto);
  }

  @PutMapping("/skills/{id}")
  public Dtos.SkillDto updateSkill(@AuthenticationPrincipal Jwt jwt, @PathVariable String id, @Valid @RequestBody Dtos.SkillDto dto) {
    return sections.updateSkill(jwt.getSubject(), id, dto);
  }

  @DeleteMapping("/skills/{id}")
  public ResponseEntity<Void> deleteSkill(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
    sections.deleteSkill(jwt.getSubject(), id);
    return ResponseEntity.noContent().build();
  }
}
