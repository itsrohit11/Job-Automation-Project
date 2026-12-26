package com.jobautomation.userprofile.internal;

import com.jobautomation.common.web.ApiException;
import com.jobautomation.userprofile.auth.AppUserRepository;
import com.jobautomation.userprofile.preferences.PreferenceService;
import com.jobautomation.userprofile.preferences.PreferencesDto;
import com.jobautomation.userprofile.profile.Employment;
import com.jobautomation.userprofile.profile.Profile;
import com.jobautomation.userprofile.profile.ProfileService;
import com.jobautomation.userprofile.profile.Repositories;
import com.jobautomation.userprofile.profile.Skill;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Service-to-service endpoints. They require a service token (role SERVICE, see ServiceTokenIssuer) and are
 * not routed by the gateway, so they cannot be reached from the browser. Only the minimum data another
 * service needs is returned (no profile text, no contact details).
 */
@RestController
@RequestMapping("/api/v1/internal")
public class InternalController {

  public record PrimaryUser(String id, String username) {}

  private final AppUserRepository users;
  private final PreferenceService preferences;
  private final ProfileService profiles;
  private final Repositories.SkillRepository skillRepository;
  private final Repositories.EmploymentRepository employmentRepository;

  public InternalController(
      AppUserRepository users,
      PreferenceService preferences,
      ProfileService profiles,
      Repositories.SkillRepository skillRepository,
      Repositories.EmploymentRepository employmentRepository) {
    this.users = users;
    this.preferences = preferences;
    this.profiles = profiles;
    this.skillRepository = skillRepository;
    this.employmentRepository = employmentRepository;
  }

  /** What the AI analysis may see of a candidate. Deliberately has NO name, e-mail, phone, address or links. */
  public record AnalysisSkill(String name, String category, String proficiency, Double years) {}

  public record AnalysisRole(String title, String company, String start, String end, boolean current, String technologies, List<String> highlights) {}

  public record AnalysisProfile(String headline, String summary, String country, Double totalYears, List<AnalysisSkill> skills, List<AnalysisRole> roles) {}

  private static final int MAX_ROLES = 6;
  private static final int MAX_HIGHLIGHTS_PER_ROLE = 4;

  /** The id of the one user, so schedulers can own their schedule without a sign-in. */
  @GetMapping("/users/primary")
  public PrimaryUser primaryUser() {
    return users
        .findFirstByEnabledTrueOrderByCreatedAtAsc()
        .map(u -> new PrimaryUser(u.getId(), u.getUsername()))
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NO_USER", "No user account exists yet"));
  }

  /** Job search filters of a user (what the discovery run applies). */
  @GetMapping("/users/{userId}/preferences")
  public PreferencesDto preferences(@PathVariable String userId) {
    if (users.findById(userId).filter(u -> u.isEnabled()).isEmpty()) {
      throw new ApiException(HttpStatus.NOT_FOUND, "NO_USER", "No such user");
    }
    return preferences.get(userId);
  }

  /**
   * Minimal candidate data for job analysis (Phase 4). Only fields a fit assessment needs; contact details
   * are never included so they can never reach a third-party model.
   */
  @GetMapping("/users/{userId}/profile-for-analysis")
  @org.springframework.transaction.annotation.Transactional(readOnly = true)
  public AnalysisProfile profileForAnalysis(@PathVariable String userId) {
    if (users.findById(userId).filter(u -> u.isEnabled()).isEmpty()) {
      throw new ApiException(HttpStatus.NOT_FOUND, "NO_USER", "No such user");
    }
    Profile profile = profiles.findOrEmpty(userId);
    var dto = profile.toDto();
    List<Skill> skills = skillRepository.findByProfileIdOrderByCategoryAscNameAsc(profile.getId());
    List<Employment> jobs = employmentRepository.findByProfileIdOrderBySortOrderAscStartDateDesc(profile.getId());
    LocalDate today = LocalDate.now();
    long months = 0;
    List<AnalysisRole> roles = new java.util.ArrayList<>();
    for (Employment e : jobs) {
      var d = e.toDto();
      LocalDate end = Boolean.TRUE.equals(d.current()) || d.endDate() == null ? today : d.endDate();
      months += Math.max(0, ChronoUnit.MONTHS.between(d.startDate(), end));
      if (roles.size() < MAX_ROLES) {
        List<String> highlights = d.bullets() == null ? List.of() : d.bullets().stream().limit(MAX_HIGHLIGHTS_PER_ROLE).map(b -> b.text()).toList();
        roles.add(new AnalysisRole(d.title(), d.company(), d.startDate().toString(), d.endDate() == null ? null : d.endDate().toString(), Boolean.TRUE.equals(d.current()), d.technologies(), highlights));
      }
    }
    List<AnalysisSkill> skillList =
        skills.stream()
            .map(Skill::toDto)
            .map(s -> new AnalysisSkill(s.name(), s.category().name(), s.proficiency().name(), s.yearsExperience() == null ? null : s.yearsExperience().doubleValue()))
            .toList();
    return new AnalysisProfile(dto.headline(), dto.summary(), dto.country(), Math.round(months / 12.0 * 10) / 10.0, skillList, roles);
  }
}
