package com.jobautomation.analysis.claude;

import java.util.List;

/** Claude's assessment after validation (clean strings, known enum values, capped list sizes). */
public record Assessment(
    String summary,
    List<SkillMatch> requiredSkills,
    List<SkillMatch> niceToHave,
    String seniorityFit,
    int yearsRequired,
    String locationFit,
    List<String> redFlags,
    List<String> atsKeywords,
    String confidence) {

  /** {@code evidence} is STRONG, PARTIAL or NONE; {@code verified} is false when the profile does not support the claim. */
  public record SkillMatch(String skill, String evidence, String candidateEvidence, boolean verified) {
    public SkillMatch withEvidence(String newEvidence, boolean newVerified) {
      return new SkillMatch(skill, newEvidence, candidateEvidence, newVerified);
    }
  }
}
