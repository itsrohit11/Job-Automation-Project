package com.jobautomation.userprofile.resume;

import com.jobautomation.userprofile.profile.Dtos;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/**
 * The structured master resume: every item has a stable id, so a tailored resume can reference the
 * exact verified facts it was built from (and a validator can reject anything that is not one of them).
 */
public record MasterResumeDocument(
    Instant generatedAt,
    @NotNull @Valid Dtos.ProfileDto personal,
    @Valid @Size(max = 50) List<Dtos.EducationDto> education,
    @Valid @Size(max = 50) List<Dtos.EmploymentDto> employment,
    @Valid @Size(max = 50) List<Dtos.ProjectDto> projects,
    @Valid @Size(max = 50) List<Dtos.CertificationDto> certifications,
    @Valid @Size(max = 200) List<Dtos.SkillDto> skills) {}
