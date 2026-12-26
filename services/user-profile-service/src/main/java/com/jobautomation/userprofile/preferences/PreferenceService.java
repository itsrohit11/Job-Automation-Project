package com.jobautomation.userprofile.preferences;

import com.jobautomation.common.web.ApiException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads and replaces the job-search preferences; the first read seeds the role list from the spec. */
@Service
public class PreferenceService {

  private static final Logger log = LoggerFactory.getLogger(PreferenceService.class);

  static final Set<String> WORK_MODES = Set.of("REMOTE", "HYBRID", "ONSITE");

  /** Initial role categories (Prompt §7). Backend and Software Engineering start enabled; the rest are opt-in. */
  static final Map<String, List<String>> DEFAULT_ROLES = new LinkedHashMap<>();

  static final Set<String> DEFAULT_ENABLED_CATEGORIES = Set.of("Backend Development", "Software Engineering");

  static {
    DEFAULT_ROLES.put("Backend Development", List.of("Java Developer", "Spring Boot Developer", "Backend Engineer", "Microservices Developer"));
    DEFAULT_ROLES.put("Software Engineering", List.of("Software Engineer", "Software Developer", "SDE I", "SDE II", "Platform Engineer"));
    DEFAULT_ROLES.put("AI and Machine Learning", List.of("AI Engineer", "Machine Learning Engineer", "Generative AI Engineer", "LLM Engineer", "AI Application Developer"));
    DEFAULT_ROLES.put("Robotics", List.of("Robotics Software Engineer", "ROS Developer", "Embedded Software Engineer"));
    DEFAULT_ROLES.put("Cloud and DevOps", List.of("Cloud Engineer", "AWS Developer", "DevOps Engineer"));
  }

  private final JobPreferenceRepository repository;

  public PreferenceService(JobPreferenceRepository repository) {
    this.repository = repository;
  }

  @Transactional
  public PreferencesDto get(String userId) {
    return toDto(getOrCreate(userId));
  }

  @Transactional
  public PreferencesDto replace(String userId, PreferencesDto dto) {
    List<String> errors = new ArrayList<>();
    Map<PreferenceItem.Type, List<String>> items = normalizeItems(dto, errors);
    List<PreferencesDto.RoleDto> roles = normalizeRoles(dto.roles(), errors);
    checkRange(errors, "salary", dto.minSalary(), dto.maxSalary());
    checkRange(errors, "experience", dto.minExperienceYears(), dto.maxExperienceYears());
    if (!errors.isEmpty()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Request validation failed", errors);
    }

    JobPreference pref = getOrCreate(userId);
    pref.setScalars(dto.minSalary(), dto.maxSalary(), dto.salaryCurrency(), dto.minExperienceYears(), dto.maxExperienceYears(), dto.postedWithinDays());
    mergeRoles(pref, roles);
    mergeItems(pref, items);
    repository.save(pref);
    log.atInfo().addKeyValue("roles", roles.size()).log("Job preferences updated");
    return toDto(pref);
  }

  // ---- persistence ----------------------------------------------------------------------------

  private JobPreference getOrCreate(String userId) {
    return repository
        .findByUserId(userId)
        .orElseGet(
            () -> {
              try {
                JobPreference created = new JobPreference(userId);
                DEFAULT_ROLES.forEach(
                    (category, titles) ->
                        titles.forEach(t -> created.getRoles().add(new PreferenceRole(category, t, DEFAULT_ENABLED_CATEGORIES.contains(category)))));
                return repository.saveAndFlush(created);
              } catch (DataIntegrityViolationException raceWithAnotherRequest) {
                return repository.findByUserId(userId).orElseThrow(() -> raceWithAnotherRequest);
              }
            });
  }

  /** Diff by title so unchanged rows keep their ids and the unique key is never violated mid-flush. */
  private static void mergeRoles(JobPreference pref, List<PreferencesDto.RoleDto> wanted) {
    Map<String, PreferenceRole> byTitle = new LinkedHashMap<>();
    pref.getRoles().forEach(r -> byTitle.put(r.getTitle().toLowerCase(Locale.ROOT), r));
    Set<String> keep = new LinkedHashSet<>();
    for (PreferencesDto.RoleDto r : wanted) {
      String key = r.title().toLowerCase(Locale.ROOT);
      keep.add(key);
      PreferenceRole existing = byTitle.get(key);
      if (existing != null) {
        existing.update(r.category(), r.isEnabled());
      } else {
        pref.getRoles().add(new PreferenceRole(r.category(), r.title(), r.isEnabled()));
      }
    }
    pref.getRoles().removeIf(r -> !keep.contains(r.getTitle().toLowerCase(Locale.ROOT)));
  }

  private static void mergeItems(JobPreference pref, Map<PreferenceItem.Type, List<String>> wanted) {
    Set<String> keep = new LinkedHashSet<>();
    Set<String> have = new LinkedHashSet<>();
    pref.getItems().forEach(i -> have.add(key(i.getType(), i.getValue())));
    wanted.forEach(
        (type, values) ->
            values.forEach(
                v -> {
                  String k = key(type, v);
                  keep.add(k);
                  if (!have.contains(k)) {
                    pref.getItems().add(new PreferenceItem(type, v));
                  }
                }));
    pref.getItems().removeIf(i -> !keep.contains(key(i.getType(), i.getValue())));
  }

  private static String key(PreferenceItem.Type type, String value) {
    return type + "|" + value.toLowerCase(Locale.ROOT);
  }

  // ---- mapping and validation -----------------------------------------------------------------

  private static PreferencesDto toDto(JobPreference p) {
    Map<PreferenceItem.Type, List<String>> grouped = new EnumMap<>(PreferenceItem.Type.class);
    for (PreferenceItem i : p.getItems()) {
      grouped.computeIfAbsent(i.getType(), t -> new ArrayList<>()).add(i.getValue());
    }
    grouped.values().forEach(list -> list.sort(String.CASE_INSENSITIVE_ORDER));
    List<PreferencesDto.RoleDto> roles =
        p.getRoles().stream().map(r -> new PreferencesDto.RoleDto(r.getCategory(), r.getTitle(), r.isEnabled())).toList();
    return new PreferencesDto(
        p.getMinSalary(),
        p.getMaxSalary(),
        p.getSalaryCurrency(),
        p.getMinExperienceYears(),
        p.getMaxExperienceYears(),
        p.getPostedWithinDays(),
        roles,
        grouped.getOrDefault(PreferenceItem.Type.LOCATION, List.of()),
        grouped.getOrDefault(PreferenceItem.Type.WORK_MODE, List.of()),
        grouped.getOrDefault(PreferenceItem.Type.REQUIRED_SKILL, List.of()),
        grouped.getOrDefault(PreferenceItem.Type.OPTIONAL_SKILL, List.of()),
        grouped.getOrDefault(PreferenceItem.Type.COMPANY_SIZE, List.of()),
        grouped.getOrDefault(PreferenceItem.Type.COMPANY_TYPE, List.of()),
        grouped.getOrDefault(PreferenceItem.Type.INDUSTRY, List.of()),
        grouped.getOrDefault(PreferenceItem.Type.EMPLOYMENT_TYPE, List.of()),
        grouped.getOrDefault(PreferenceItem.Type.EXCLUDED_COMPANY, List.of()),
        grouped.getOrDefault(PreferenceItem.Type.EXCLUDED_TITLE, List.of()),
        grouped.getOrDefault(PreferenceItem.Type.EXCLUDED_KEYWORD, List.of()));
  }

  static Map<PreferenceItem.Type, List<String>> normalizeItems(PreferencesDto dto, List<String> errors) {
    Map<PreferenceItem.Type, List<String>> out = new EnumMap<>(PreferenceItem.Type.class);
    out.put(PreferenceItem.Type.LOCATION, normalize("locations", dto.locations(), errors, false));
    List<String> modes = normalize("workModes", dto.workModes(), errors, true);
    modes.stream()
        .filter(m -> !WORK_MODES.contains(m))
        .forEach(m -> errors.add("workModes: \"" + m + "\" is not one of REMOTE, HYBRID, ONSITE"));
    out.put(PreferenceItem.Type.WORK_MODE, modes);
    out.put(PreferenceItem.Type.REQUIRED_SKILL, normalize("requiredSkills", dto.requiredSkills(), errors, false));
    out.put(PreferenceItem.Type.OPTIONAL_SKILL, normalize("optionalSkills", dto.optionalSkills(), errors, false));
    out.put(PreferenceItem.Type.COMPANY_SIZE, normalize("companySizes", dto.companySizes(), errors, false));
    out.put(PreferenceItem.Type.COMPANY_TYPE, normalize("companyTypes", dto.companyTypes(), errors, false));
    out.put(PreferenceItem.Type.INDUSTRY, normalize("industries", dto.industries(), errors, false));
    out.put(PreferenceItem.Type.EMPLOYMENT_TYPE, normalize("employmentTypes", dto.employmentTypes(), errors, false));
    out.put(PreferenceItem.Type.EXCLUDED_COMPANY, normalize("excludedCompanies", dto.excludedCompanies(), errors, false));
    out.put(PreferenceItem.Type.EXCLUDED_TITLE, normalize("excludedTitles", dto.excludedTitles(), errors, false));
    out.put(PreferenceItem.Type.EXCLUDED_KEYWORD, normalize("excludedKeywords", dto.excludedKeywords(), errors, false));
    return out;
  }

  /** Trims, drops blanks and case-insensitive duplicates (keeping the first spelling), enforces the length limit. */
  static List<String> normalize(String field, List<String> values, List<String> errors, boolean upperCase) {
    List<String> out = new ArrayList<>();
    if (values == null) {
      return out;
    }
    Set<String> seen = new LinkedHashSet<>();
    for (String raw : values) {
      if (raw == null || raw.isBlank()) {
        continue;
      }
      String v = raw.strip();
      if (v.length() > 150) {
        errors.add(field + ": an entry is longer than 150 characters");
        continue;
      }
      if (upperCase) {
        v = v.toUpperCase(Locale.ROOT);
      }
      if (seen.add(v.toLowerCase(Locale.ROOT))) {
        out.add(v);
      }
    }
    return out;
  }

  static List<PreferencesDto.RoleDto> normalizeRoles(List<PreferencesDto.RoleDto> roles, List<String> errors) {
    List<PreferencesDto.RoleDto> out = new ArrayList<>();
    if (roles == null) {
      return out;
    }
    Set<String> seen = new LinkedHashSet<>();
    for (PreferencesDto.RoleDto r : roles) {
      String title = r.title().strip();
      if (!seen.add(title.toLowerCase(Locale.ROOT))) {
        errors.add("roles: \"" + title + "\" appears more than once");
        continue;
      }
      out.add(new PreferencesDto.RoleDto(r.category().strip(), title, r.isEnabled()));
    }
    return out;
  }

  private static void checkRange(List<String> errors, String label, BigDecimal min, BigDecimal max) {
    if (min != null && max != null && max.compareTo(min) < 0) {
      errors.add(label + ": maximum must not be less than the minimum");
    }
  }
}
