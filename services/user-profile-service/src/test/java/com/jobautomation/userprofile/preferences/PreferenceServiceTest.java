package com.jobautomation.userprofile.preferences;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.jobautomation.common.web.ApiException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PreferenceServiceTest {

  private final JobPreferenceRepository repository = mock(JobPreferenceRepository.class);
  private PreferenceService service;
  private JobPreference stored;

  @BeforeEach
  void setUp() {
    service = new PreferenceService(repository);
    when(repository.findByUserId("u1")).thenAnswer(inv -> Optional.ofNullable(stored));
    when(repository.saveAndFlush(any(JobPreference.class))).thenAnswer(inv -> stored = inv.getArgument(0));
    when(repository.save(any(JobPreference.class))).thenAnswer(inv -> stored = inv.getArgument(0));
  }

  private static PreferencesDto dto(List<PreferencesDto.RoleDto> roles, List<String> locations, List<String> workModes, BigDecimal minSalary, BigDecimal maxSalary) {
    return new PreferencesDto(minSalary, maxSalary, "INR", null, null, null, roles, locations, workModes, null, null, null, null, null, null, null, null, null);
  }

  private static List<String> errorsOf(Runnable action) {
    try {
      action.run();
    } catch (ApiException e) {
      assertThat(e.getCode()).isEqualTo("VALIDATION_FAILED");
      return e.getDetails();
    }
    throw new AssertionError("expected a validation error");
  }

  @Test
  void firstReadSeedsTheRoleCategoriesFromTheSpec() {
    PreferencesDto prefs = service.get("u1");
    assertThat(prefs.roles()).hasSize(20);
    assertThat(prefs.roles()).extracting(PreferencesDto.RoleDto::category).contains("Backend Development", "Software Engineering", "AI and Machine Learning", "Robotics", "Cloud and DevOps");
    assertThat(prefs.roles()).anyMatch(r -> r.title().equals("Spring Boot Developer") && r.isEnabled());
    assertThat(prefs.roles()).anyMatch(r -> r.title().equals("ROS Developer") && !r.isEnabled());
    assertThat(prefs.salaryCurrency()).isEqualTo("INR");
  }

  @Test
  void replacingKeepsUnchangedRolesAndAppliesEditsAdditionsAndRemovals() {
    service.get("u1");
    String javaId = stored.getRoles().stream().filter(r -> r.getTitle().equals("Java Developer")).findFirst().orElseThrow().toString();

    PreferencesDto result =
        service.replace(
            "u1",
            dto(
                List.of(
                    new PreferencesDto.RoleDto("Backend Development", "Java Developer", false),
                    new PreferencesDto.RoleDto("Data", "Data Engineer", true)),
                List.of(" Mumbai ", "mumbai", "Pune", ""),
                List.of("remote", "Hybrid"),
                new BigDecimal("1000000"),
                new BigDecimal("2500000")));

    assertThat(result.roles()).extracting(PreferencesDto.RoleDto::title).containsExactlyInAnyOrder("Java Developer", "Data Engineer");
    assertThat(result.roles()).filteredOn(r -> r.title().equals("Java Developer")).first().extracting(PreferencesDto.RoleDto::isEnabled).isEqualTo(false);
    assertThat(result.locations()).containsExactlyInAnyOrder("Mumbai", "Pune");
    assertThat(result.workModes()).containsExactlyInAnyOrder("REMOTE", "HYBRID");
    assertThat(result.minSalary()).isEqualByComparingTo("1000000");
    assertThat(javaId).isNotBlank();
  }

  @Test
  void replacingWithEmptyListsClearsThem() {
    service.replace("u1", dto(List.of(), List.of("Mumbai"), List.of("REMOTE"), null, null));
    PreferencesDto cleared = service.replace("u1", dto(List.of(), List.of(), List.of(), null, null));
    assertThat(cleared.roles()).isEmpty();
    assertThat(cleared.locations()).isEmpty();
    assertThat(cleared.workModes()).isEmpty();
  }

  @Test
  void invalidWorkModesAreReported() {
    assertThat(errorsOf(() -> service.replace("u1", dto(List.of(), List.of(), List.of("OFFICE"), null, null))))
        .anyMatch(m -> m.contains("OFFICE"));
  }

  @Test
  void salaryAndExperienceRangesMustBeConsistent() {
    assertThat(errorsOf(() -> service.replace("u1", dto(List.of(), List.of(), List.of(), new BigDecimal("2000000"), new BigDecimal("1000000")))))
        .anyMatch(m -> m.startsWith("salary"));
    PreferencesDto badExperience = new PreferencesDto(null, null, "INR", new BigDecimal("5"), new BigDecimal("2"), null, List.of(), null, null, null, null, null, null, null, null, null, null, null);
    assertThat(errorsOf(() -> service.replace("u1", badExperience))).anyMatch(m -> m.startsWith("experience"));
  }

  @Test
  void duplicateRoleTitlesAreRejected() {
    assertThat(
            errorsOf(
                () ->
                    service.replace(
                        "u1",
                        dto(List.of(new PreferencesDto.RoleDto("A", "Java Developer", true), new PreferencesDto.RoleDto("B", "java developer", true)), List.of(), List.of(), null, null))))
        .anyMatch(m -> m.contains("more than once"));
  }

  @Test
  void normalizeTrimsDedupesAndEnforcesLength() {
    List<String> errors = new java.util.ArrayList<>();
    assertThat(PreferenceService.normalize("x", List.of(" A ", "a", "B", " ", "b "), errors, false)).containsExactly("A", "B");
    PreferenceService.normalize("x", List.of("y".repeat(151)), errors, false);
    assertThat(errors).hasSize(1);
    assertThatThrownBy(() -> service.replace("u1", dto(List.of(), List.of("z".repeat(200)), List.of(), null, null))).isInstanceOf(ApiException.class);
  }
}
