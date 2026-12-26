package com.jobautomation.analysis.claude;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Computes the 0-100 score in code from the verified assessment, so it is reproducible and cannot be talked up by
 * the model or by text inside a job posting.
 *
 * <pre>
 *   required skills   60 points  (STRONG = 1, PARTIAL = 0.5, NONE = 0; no listed skills = neutral 0.5)
 *   nice to have      10 points  (same scale; none listed = neutral 0.5)
 *   seniority + years 20 points  (MATCH 1, OVER 0.75, UNDER 0.35; times candidate years / years required, at least 0.3)
 *   location          10 points  (MATCH 1, UNKNOWN 0.6, MISMATCH 0)
 *   red flags         -4 each, at most -12
 * </pre>
 */
public final class Scorer {

  public record Score(int score, String recommendation, Map<String, Object> breakdown) {}

  private final int strongMatch;
  private final int consider;

  public Scorer(int strongMatch, int consider) {
    this.strongMatch = strongMatch;
    this.consider = consider;
  }

  public Score score(Assessment a, double candidateYears) {
    double required = coverage(a.requiredSkills());
    double nice = coverage(a.niceToHave());
    double seniority =
        switch (a.seniorityFit()) {
          case "MATCH" -> 1.0;
          case "OVER" -> 0.75;
          default -> 0.35;
        };
    double yearsFactor = 1.0;
    if (a.yearsRequired() > 0 && candidateYears < a.yearsRequired()) {
      yearsFactor = Math.max(0.3, candidateYears / a.yearsRequired());
    }
    double seniorityFactor = seniority * yearsFactor;
    double location =
        switch (a.locationFit()) {
          case "MATCH" -> 1.0;
          case "UNKNOWN" -> 0.6;
          default -> 0.0;
        };
    int penalty = Math.min(12, 4 * a.redFlags().size());
    double raw = 60 * required + 10 * nice + 20 * seniorityFactor + 10 * location - penalty;
    int score = (int) Math.max(0, Math.min(100, Math.round(raw)));
    String recommendation = score >= strongMatch ? "STRONG_MATCH" : score >= consider ? "CONSIDER" : "SKIP";

    Map<String, Object> b = new LinkedHashMap<>();
    b.put("requiredCoverage", round(required));
    b.put("niceToHaveCoverage", round(nice));
    b.put("seniorityFactor", round(seniorityFactor));
    b.put("locationFactor", round(location));
    b.put("redFlagPenalty", penalty);
    b.put("candidateYears", round(candidateYears));
    b.put("unverifiedClaims", unverified(a.requiredSkills()) + unverified(a.niceToHave()));
    return new Score(score, recommendation, b);
  }

  private static double coverage(List<Assessment.SkillMatch> skills) {
    if (skills.isEmpty()) return 0.5;
    double sum = 0;
    for (Assessment.SkillMatch m : skills) {
      sum += switch (m.evidence()) {
        case "STRONG" -> 1.0;
        case "PARTIAL" -> 0.5;
        default -> 0.0;
      };
    }
    return sum / skills.size();
  }

  private static long unverified(List<Assessment.SkillMatch> skills) {
    return skills.stream().filter(m -> !m.verified()).count();
  }

  private static double round(double v) {
    return Math.round(v * 100.0) / 100.0;
  }
}
