package com.jobautomation.userprofile.preferences;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * All job-search filters (Prompt §7). Every list may be empty. Saving replaces everything, so the
 * UI always sends the complete document.
 */
public record PreferencesDto(
    @DecimalMin("0") BigDecimal minSalary,
    @DecimalMin("0") BigDecimal maxSalary,
    @Pattern(regexp = "^[A-Z]{3}$", message = "must be a 3-letter currency code such as INR") String salaryCurrency,
    @DecimalMin("0") @DecimalMax("60") BigDecimal minExperienceYears,
    @DecimalMin("0") @DecimalMax("60") BigDecimal maxExperienceYears,
    @Min(1) @Max(90) Integer postedWithinDays,
    @Valid @Size(max = 200) List<RoleDto> roles,
    @Size(max = 100) List<String> locations,
    @Size(max = 3) List<String> workModes,
    @Size(max = 100) List<String> requiredSkills,
    @Size(max = 100) List<String> optionalSkills,
    @Size(max = 100) List<String> companySizes,
    @Size(max = 100) List<String> companyTypes,
    @Size(max = 100) List<String> industries,
    @Size(max = 100) List<String> employmentTypes,
    @Size(max = 100) List<String> excludedCompanies,
    @Size(max = 100) List<String> excludedTitles,
    @Size(max = 100) List<String> excludedKeywords) {

  /** One job title to search for, grouped by category; disabled roles are kept but not searched. */
  public record RoleDto(@NotBlank @Size(max = 100) String category, @NotBlank @Size(max = 150) String title, Boolean enabled) {

    public boolean isEnabled() {
      return enabled == null || enabled;
    }
  }
}
