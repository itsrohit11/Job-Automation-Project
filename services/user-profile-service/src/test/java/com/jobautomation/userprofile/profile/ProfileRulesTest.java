package com.jobautomation.userprofile.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jobautomation.common.web.ApiException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ProfileRulesTest {

  private static Dtos.EmploymentDto job(LocalDate start, LocalDate end, Boolean current, List<Dtos.BulletDto> bullets) {
    return new Dtos.EmploymentDto(null, " Accelya ", " Software Engineer ", null, null, start, end, current, null, null, null, bullets);
  }

  private static List<String> detailsOf(Runnable action) {
    try {
      action.run();
    } catch (ApiException e) {
      assertThat(e.getStatus().value()).isEqualTo(400);
      assertThat(e.getCode()).isEqualTo("VALIDATION_FAILED");
      return e.getDetails();
    }
    throw new AssertionError("expected a validation error");
  }

  @Test
  void aFinishedJobNeedsAnEndDateAndACurrentJobMustNotHaveOne() {
    LocalDate start = LocalDate.of(2022, 7, 1);
    assertThat(detailsOf(() -> new Employment("p1", job(start, null, false, List.of()))))
        .anyMatch(m -> m.contains("end date is required"));
    assertThat(detailsOf(() -> new Employment("p1", job(start, LocalDate.of(2023, 1, 1), true, List.of()))))
        .anyMatch(m -> m.contains("current position must not have an end date"));
    assertThat(new Employment("p1", job(start, null, true, List.of())).toDto().current()).isTrue();
  }

  @Test
  void endBeforeStartIsRejectedEverywhere() {
    LocalDate later = LocalDate.of(2024, 1, 1);
    LocalDate earlier = LocalDate.of(2023, 1, 1);
    assertThat(detailsOf(() -> new Employment("p", job(later, earlier, false, List.of())))).anyMatch(m -> m.contains("before the start date"));
    assertThat(detailsOf(() -> new Education("p", new Dtos.EducationDto(null, "IIT", "BTech", null, later, earlier, null, null, null))))
        .hasSize(1);
    assertThat(detailsOf(() -> new Project("p", new Dtos.ProjectDto(null, "App", null, null, later, earlier, null, null, null, null))))
        .hasSize(1);
    assertThat(detailsOf(() -> new Certification("p", new Dtos.CertificationDto(null, "AWS", null, later, earlier, null, null, null))))
        .hasSize(1);
  }

  @Test
  void textIsTrimmedAndBlankOptionalFieldsBecomeNull() {
    Employment e = new Employment("p", new Dtos.EmploymentDto(null, " Accelya ", " Engineer ", "   ", "", LocalDate.of(2022, 7, 1), null, true, " ", null, null, null));
    Dtos.EmploymentDto dto = e.toDto();
    assertThat(dto.company()).isEqualTo("Accelya");
    assertThat(dto.title()).isEqualTo("Engineer");
    assertThat(dto.location()).isNull();
    assertThat(dto.employmentType()).isNull();
    assertThat(dto.summary()).isNull();
    assertThat(dto.sortOrder()).isZero();
  }

  @Test
  void bulletsKeepTheirIdsWhenTheirTextOrOrderChanges() {
    Employment e = new Employment("p", job(LocalDate.of(2022, 7, 1), null, true, List.of(new Dtos.BulletDto(null, "First"), new Dtos.BulletDto(null, "Second"))));
    List<Dtos.BulletDto> created = e.toDto().bullets();
    assertThat(created).extracting(Dtos.BulletDto::text).containsExactly("First", "Second");

    // swap the order, edit one, add one
    e.apply(
        job(
            LocalDate.of(2022, 7, 1),
            null,
            true,
            List.of(new Dtos.BulletDto(created.get(1).id(), "Second (edited)"), new Dtos.BulletDto(created.get(0).id(), "First"), new Dtos.BulletDto(null, "Third"))));
    List<Dtos.BulletDto> after = e.toDto().bullets();
    assertThat(after).extracting(Dtos.BulletDto::text).containsExactly("Second (edited)", "First", "Third");
    assertThat(after.get(0).id()).isEqualTo(created.get(1).id());
    assertThat(after.get(1).id()).isEqualTo(created.get(0).id());
    assertThat(after.get(2).id()).isNotNull().isNotIn(created.get(0).id(), created.get(1).id());

    // remove the first one
    e.apply(job(LocalDate.of(2022, 7, 1), null, true, List.of(new Dtos.BulletDto(after.get(1).id(), "First"))));
    assertThat(e.toDto().bullets()).extracting(Dtos.BulletDto::text).containsExactly("First");
  }

  @Test
  void aClientCannotChooseTheIdOfANewBulletOnAnEditButImportKeepsIds() {
    String chosen = "11111111-1111-1111-1111-111111111111";
    Employment e = new Employment("p", job(LocalDate.of(2022, 7, 1), null, true, List.of()));
    e.apply(job(LocalDate.of(2022, 7, 1), null, true, List.of(new Dtos.BulletDto(chosen, "Injected id"))));
    assertThat(e.toDto().bullets().get(0).id()).isNotEqualTo(chosen);

    Employment imported = new Employment("p", job(LocalDate.of(2022, 7, 1), null, true, List.of(new Dtos.BulletDto(chosen, "Kept id"))));
    assertThat(imported.toDto().bullets().get(0).id()).isEqualTo(chosen);
  }

  @Test
  void bulletsAreTrimmed() {
    List<Dtos.BulletDto> in = new ArrayList<>(List.of(new Dtos.BulletDto(null, "  Built REST APIs  ")));
    assertThat(new Project("p", new Dtos.ProjectDto(null, "App", null, null, null, null, null, null, null, in)).toDto().bullets().get(0).text())
        .isEqualTo("Built REST APIs");
  }

  @Test
  void profileBlankFieldsBecomeNull() {
    Profile p = new Profile("u1");
    p.apply(new Dtos.ProfileDto(" Rohit ", "", "  ", null, "Mumbai", "India", null, null, null, "  ", 30));
    Dtos.ProfileDto dto = p.toDto();
    assertThat(dto.fullName()).isEqualTo("Rohit");
    assertThat(dto.headline()).isNull();
    assertThat(dto.email()).isNull();
    assertThat(dto.summary()).isNull();
    assertThat(dto.noticePeriodDays()).isEqualTo(30);
  }

  @Test
  void rulesCleanReturnsNullForBlank() {
    assertThat(Rules.clean(null)).isNull();
    assertThat(Rules.clean("   ")).isNull();
    assertThat(Rules.clean(" x ")).isEqualTo("x");
    assertThatThrownBy(() -> Rules.throwIfAny(List.of("a"))).isInstanceOf(ApiException.class);
  }
}
