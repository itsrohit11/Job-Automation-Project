package com.jobautomation.userprofile.profile;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Request/response shapes of the profile sections. {@code id} is empty when creating; the server
 * assigns it. Optional flags use wrapper types because Jackson 3 rejects a missing primitive.
 */
public final class Dtos {

  /** Only http(s) links are accepted: a stored "javascript:" link must never reach a page or a resume. */
  public static final String HTTP_URL = "^(https?://\\S+)?$";

  private Dtos() {}

  public record ProfileDto(
      @Size(max = 200) String fullName,
      @Size(max = 200) String headline,
      @Email @Size(max = 200) String email,
      @Size(max = 40) String phone,
      @Size(max = 100) String city,
      @Size(max = 100) String country,
      @Size(max = 300) @Pattern(regexp = HTTP_URL, message = "must be an http(s) link") String linkedinUrl,
      @Size(max = 300) @Pattern(regexp = HTTP_URL, message = "must be an http(s) link") String githubUrl,
      @Size(max = 300) @Pattern(regexp = HTTP_URL, message = "must be an http(s) link") String portfolioUrl,
      @Size(max = 5000) String summary,
      @Min(0) @Max(365) Integer noticePeriodDays) {}

  public record BulletDto(String id, @NotBlank @Size(max = 1000) String text) {}

  public record EducationDto(
      String id,
      @NotBlank @Size(max = 200) String institution,
      @NotBlank @Size(max = 200) String degree,
      @Size(max = 200) String fieldOfStudy,
      LocalDate startDate,
      LocalDate endDate,
      @Size(max = 60) String grade,
      @Size(max = 5000) String description,
      Integer sortOrder) {}

  public record EmploymentDto(
      String id,
      @NotBlank @Size(max = 200) String company,
      @NotBlank @Size(max = 200) String title,
      @Size(max = 200) String location,
      @Size(max = 40) String employmentType,
      @NotNull LocalDate startDate,
      LocalDate endDate,
      Boolean current,
      @Size(max = 5000) String summary,
      @Size(max = 500) String technologies,
      Integer sortOrder,
      @Valid @Size(max = 30) List<BulletDto> bullets) {}

  public record ProjectDto(
      String id,
      @NotBlank @Size(max = 200) String name,
      @Size(max = 200) String role,
      @Size(max = 300) @Pattern(regexp = HTTP_URL, message = "must be an http(s) link") String url,
      LocalDate startDate,
      LocalDate endDate,
      @Size(max = 5000) String summary,
      @Size(max = 500) String technologies,
      Integer sortOrder,
      @Valid @Size(max = 30) List<BulletDto> bullets) {}

  public record CertificationDto(
      String id,
      @NotBlank @Size(max = 200) String name,
      @Size(max = 200) String issuer,
      LocalDate issueDate,
      LocalDate expiryDate,
      @Size(max = 200) String credentialId,
      @Size(max = 300) @Pattern(regexp = HTTP_URL, message = "must be an http(s) link") String credentialUrl,
      Integer sortOrder) {}

  public record SkillDto(
      String id,
      @NotBlank @Size(max = 100) String name,
      @NotNull SkillCategory category,
      @NotNull Proficiency proficiency,
      @DecimalMin("0") @DecimalMax("60") BigDecimal yearsExperience) {}

  public enum SkillCategory {
    LANGUAGE,
    FRAMEWORK,
    DATABASE,
    CLOUD,
    DEVOPS,
    AI_ML,
    MESSAGING,
    TESTING,
    TOOL,
    OTHER
  }

  public enum Proficiency {
    BEGINNER,
    INTERMEDIATE,
    ADVANCED,
    EXPERT
  }
}
