package com.jobautomation.userprofile.resume;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jobautomation.common.web.ApiException;
import com.jobautomation.userprofile.profile.Dtos;
import com.jobautomation.userprofile.profile.Profile;
import com.jobautomation.userprofile.profile.ProfileService;
import com.jobautomation.userprofile.profile.Repositories;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class MasterResumeServiceTest {

  private final ProfileService profiles = mock(ProfileService.class);
  private final Repositories.ProfileRepository profileRepository = mock(Repositories.ProfileRepository.class);
  private final Repositories.EducationRepository education = mock(Repositories.EducationRepository.class);
  private final Repositories.EmploymentRepository employment = mock(Repositories.EmploymentRepository.class);
  private final Repositories.ProjectRepository projects = mock(Repositories.ProjectRepository.class);
  private final Repositories.CertificationRepository certifications = mock(Repositories.CertificationRepository.class);
  private final Repositories.SkillRepository skills = mock(Repositories.SkillRepository.class);
  private final MasterResumeVersionRepository versions = mock(MasterResumeVersionRepository.class);
  private final JsonMapper json = JsonMapper.builder().build();
  private final EntityManager entityManager = mock(EntityManager.class);
  private MasterResumeService service;
  private Profile profile;

  @BeforeEach
  void setUp() {
    profile = new Profile("u1");
    when(profiles.getOrCreate("u1")).thenReturn(profile);
    when(profiles.findOrEmpty("u1")).thenReturn(profile);
    when(profileRepository.findById(profile.getId())).thenReturn(Optional.of(profile));
    when(education.findByProfileIdOrderBySortOrderAscStartDateDesc(profile.getId())).thenReturn(List.of());
    when(employment.findByProfileIdOrderBySortOrderAscStartDateDesc(profile.getId())).thenReturn(List.of());
    when(projects.findByProfileIdOrderBySortOrderAscStartDateDesc(profile.getId())).thenReturn(List.of());
    when(certifications.findByProfileIdOrderBySortOrderAscIssueDateDesc(profile.getId())).thenReturn(List.of());
    when(skills.findByProfileIdOrderByCategoryAscNameAsc(profile.getId())).thenReturn(List.of());
    when(versions.save(any(MasterResumeVersion.class))).thenAnswer(inv -> inv.getArgument(0));
    service = new MasterResumeService(profiles, profileRepository, education, employment, projects, certifications, skills, versions, json, entityManager);
  }

  private static Dtos.ProfileDto person() {
    return new Dtos.ProfileDto("Rohit", null, null, null, "Mumbai", "India", null, null, null, null, null);
  }

  private static List<String> errorsOf(Runnable action) {
    try {
      action.run();
    } catch (ApiException e) {
      return e.getDetails();
    }
    throw new AssertionError("expected a validation error");
  }

  @Test
  void snapshotsAreNumberedFromOneAndCarryAContentHash() {
    when(versions.findFirstByUserIdOrderByVersionNumberDesc("u1")).thenReturn(Optional.empty());
    MasterResumeService.SnapshotSummary first = service.createSnapshot("u1", " baseline ", null);
    assertThat(first.versionNumber()).isEqualTo(1);
    assertThat(first.label()).isEqualTo("baseline");
    assertThat(first.contentSha256()).matches("^[0-9a-f]{64}$");

    MasterResumeVersion v1 = new MasterResumeVersion("u1", 4, null, "{}", "x", null);
    when(versions.findFirstByUserIdOrderByVersionNumberDesc("u1")).thenReturn(Optional.of(v1));
    assertThat(service.createSnapshot("u1", null, "resume.pdf").versionNumber()).isEqualTo(5);
  }

  @Test
  void aSnapshotWhoseContentWasTamperedWithFailsItsIntegrityCheck() {
    MasterResumeVersion tampered = new MasterResumeVersion("u1", 1, null, "{\"personal\":{}}", "0".repeat(64), null);
    when(versions.findByIdAndUserId(tampered.getId(), "u1")).thenReturn(Optional.of(tampered));
    org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.getSnapshot("u1", tampered.getId()))
        .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("SNAPSHOT_CORRUPT"));
  }

  @Test
  void aSnapshotRoundTripsThroughJson() {
    when(versions.findFirstByUserIdOrderByVersionNumberDesc("u1")).thenReturn(Optional.empty());
    MasterResumeService.SnapshotSummary summary = service.createSnapshot("u1", null, null);
    org.mockito.ArgumentCaptor<MasterResumeVersion> saved = org.mockito.ArgumentCaptor.forClass(MasterResumeVersion.class);
    verify(versions).save(saved.capture());
    when(versions.findByIdAndUserId(summary.id(), "u1")).thenReturn(Optional.of(saved.getValue()));

    MasterResumeService.SnapshotDetail detail = service.getSnapshot("u1", summary.id());
    assertThat(detail.summary().versionNumber()).isEqualTo(1);
    assertThat(detail.document().personal()).isNotNull();
  }

  @Test
  void importRejectsMalformedAndDuplicateIdsAndDuplicateSkillsBeforeTouchingTheDatabase() {
    String id = "33333333-3333-3333-3333-333333333333";
    MasterResumeDocument doc =
        new MasterResumeDocument(
            null,
            person(),
            List.of(new Dtos.EducationDto("not-a-uuid", "IIT", "BTech", null, null, null, null, null, null)),
            List.of(
                new Dtos.EmploymentDto(id, "A", "Engineer", null, null, LocalDate.of(2022, 1, 1), null, true, null, null, null, List.of(new Dtos.BulletDto(id, "x")))),
            List.of(),
            List.of(),
            List.of(
                new Dtos.SkillDto(null, "Java", Dtos.SkillCategory.LANGUAGE, Dtos.Proficiency.EXPERT, null),
                new Dtos.SkillDto(null, " java ", Dtos.SkillCategory.LANGUAGE, Dtos.Proficiency.EXPERT, null)));

    List<String> errors = errorsOf(() -> service.importDocument("u1", doc));
    assertThat(errors).anyMatch(m -> m.contains("not a UUID"));
    assertThat(errors).anyMatch(m -> m.contains("used more than once"));
    assertThat(errors).anyMatch(m -> m.contains("appears more than once"));
    verify(skills, never()).deleteByProfileId(any());
  }

  @Test
  void importReplacesEverythingAndReportsCounts() {
    MasterResumeDocument doc =
        new MasterResumeDocument(
            null,
            person(),
            List.of(new Dtos.EducationDto(null, "IIT", "BTech", null, null, null, null, null, null)),
            List.of(new Dtos.EmploymentDto(null, "Accelya", "Engineer", null, null, LocalDate.of(2022, 7, 1), null, true, null, null, null, List.of(new Dtos.BulletDto(null, "Built APIs")))),
            List.of(),
            List.of(),
            List.of(new Dtos.SkillDto(null, "Java", Dtos.SkillCategory.LANGUAGE, Dtos.Proficiency.EXPERT, null)));

    MasterResumeService.ImportResult result = service.importDocument("u1", doc);
    assertThat(result).isEqualTo(new MasterResumeService.ImportResult(1, 1, 0, 0, 1));
    verify(skills).deleteByProfileId(profile.getId());
    verify(entityManager).flush();
    assertThat(profile.toDto().fullName()).isEqualTo("Rohit");
  }

  @Test
  void hashIsStableForTheSameContent() {
    assertThat(MasterResumeService.sha256("abc")).isEqualTo(MasterResumeService.sha256("abc")).isNotEqualTo(MasterResumeService.sha256("abd"));
  }
}
