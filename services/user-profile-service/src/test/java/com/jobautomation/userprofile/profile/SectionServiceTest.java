package com.jobautomation.userprofile.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jobautomation.common.web.ApiException;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class SectionServiceTest {

  private final Repositories.EducationRepository education = mock(Repositories.EducationRepository.class);
  private final Repositories.EmploymentRepository employment = mock(Repositories.EmploymentRepository.class);
  private final Repositories.ProjectRepository projects = mock(Repositories.ProjectRepository.class);
  private final Repositories.CertificationRepository certifications = mock(Repositories.CertificationRepository.class);
  private final Repositories.SkillRepository skills = mock(Repositories.SkillRepository.class);
  private final ProfileService profiles = mock(ProfileService.class);
  private SectionService service;
  private Profile profile;

  @BeforeEach
  void setUp() {
    profile = new Profile("user-1");
    when(profiles.getOrCreate("user-1")).thenReturn(profile);
    when(profiles.findOrEmpty("user-1")).thenReturn(profile);
    service = new SectionService(profiles, education, employment, projects, certifications, skills);
    when(skills.save(any(Skill.class))).thenAnswer(inv -> inv.getArgument(0));
    when(education.save(any(Education.class))).thenAnswer(inv -> inv.getArgument(0));
  }

  private static Dtos.SkillDto skill(String name) {
    return new Dtos.SkillDto(null, name, Dtos.SkillCategory.LANGUAGE, Dtos.Proficiency.ADVANCED, new BigDecimal("3.5"));
  }

  @Test
  void aSkillNameCanOnlyBeUsedOncePerProfileIgnoringCase() {
    when(skills.existsByProfileIdAndNameIgnoreCase(profile.getId(), "Java")).thenReturn(true);
    assertThatThrownBy(() -> service.createSkill("user-1", skill(" Java ")))
        .isInstanceOfSatisfying(ApiException.class, e -> {
          assertThat(e.getStatus().value()).isEqualTo(409);
          assertThat(e.getCode()).isEqualTo("DUPLICATE_SKILL");
        });
  }

  /** Regression: on a new installation the lists tried to create the profile in a read-only transaction (HTTP 500). */
  @Test
  void readingNeverCreatesTheProfile() {
    assertThat(service.listSkills("user-1")).isEmpty();
    assertThat(service.listEducation("user-1")).isEmpty();
    assertThat(service.listEmployment("user-1")).isEmpty();
    assertThat(service.listProjects("user-1")).isEmpty();
    assertThat(service.listCertifications("user-1")).isEmpty();
    verify(profiles, never()).getOrCreate(anyString());
  }

  @Test
  void createIgnoresAnIdChosenByTheClient() {
    Dtos.SkillDto withChosenId = new Dtos.SkillDto("22222222-2222-2222-2222-222222222222", "Spring Boot", Dtos.SkillCategory.FRAMEWORK, Dtos.Proficiency.EXPERT, null);
    Dtos.SkillDto created = service.createSkill("user-1", withChosenId);
    assertThat(created.id()).isNotEqualTo("22222222-2222-2222-2222-222222222222").isNotBlank();
  }

  @Test
  void itemsAreAlwaysLookedUpWithinTheUsersOwnProfile() {
    when(education.findByIdAndProfileId(anyString(), anyString())).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.deleteEducation("user-1", "someone-elses-id"))
        .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus().value()).isEqualTo(404));
    verify(education).findByIdAndProfileId("someone-elses-id", profile.getId());
  }

  @Test
  void updatingAnItemChangesItInPlace() {
    Education existing = new Education(profile.getId(), new Dtos.EducationDto(null, "IIT", "BTech", null, null, null, null, null, null));
    when(education.findByIdAndProfileId(existing.getId(), profile.getId())).thenReturn(Optional.of(existing));
    when(education.save(existing)).thenReturn(existing);

    Dtos.EducationDto updated = service.updateEducation("user-1", existing.getId(), new Dtos.EducationDto(null, "NIT", "BTech", "CS", null, null, "8.5", null, 2));
    assertThat(updated.id()).isEqualTo(existing.getId());
    assertThat(updated.institution()).isEqualTo("NIT");
    assertThat(updated.sortOrder()).isEqualTo(2);
  }

  @Test
  void creatingAnEducationEntryStoresItAgainstTheProfile() {
    Dtos.EducationDto created = service.createEducation("user-1", new Dtos.EducationDto("ignored", "IIT", "BTech", null, null, null, null, null, null));
    ArgumentCaptor<Education> saved = ArgumentCaptor.forClass(Education.class);
    verify(education).save(saved.capture());
    assertThat(saved.getValue().toDto().institution()).isEqualTo("IIT");
    assertThat(created.id()).isNotEqualTo("ignored");
  }
}
