package com.jobautomation.analysis.claude;

import com.jobautomation.analysis.application.ProfileClient;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Anti-hallucination step. A claim that the candidate has a skill is kept only when the skill (or the quoted
 * evidence) really appears in the profile text that was sent. Everything else is downgraded to NONE, so the score
 * can never be raised by a skill the candidate does not have.
 */
public final class SkillEvidenceChecker {

  private SkillEvidenceChecker() {}

  /** All profile text that can serve as evidence, normalised for matching. */
  public static String corpus(ProfileClient.AnalysisProfile profile) {
    StringBuilder sb = new StringBuilder();
    append(sb, profile.headline());
    append(sb, profile.summary());
    if (profile.skills() != null) profile.skills().forEach(s -> append(sb, s.name()));
    if (profile.roles() != null) {
      profile.roles().forEach(
          r -> {
            append(sb, r.title());
            append(sb, r.technologies());
            if (r.highlights() != null) r.highlights().forEach(h -> append(sb, h));
          });
    }
    return normalise(sb.toString());
  }

  public static Assessment verify(Assessment a, String corpus) {
    return new Assessment(a.summary(), verifyAll(a.requiredSkills(), corpus), verifyAll(a.niceToHave(), corpus), a.seniorityFit(), a.yearsRequired(), a.locationFit(), a.redFlags(), a.atsKeywords(), a.confidence());
  }

  private static List<Assessment.SkillMatch> verifyAll(List<Assessment.SkillMatch> in, String corpus) {
    List<Assessment.SkillMatch> out = new ArrayList<>();
    for (Assessment.SkillMatch m : in) {
      if ("NONE".equals(m.evidence())) {
        out.add(m);
      } else if (contains(corpus, m.skill()) || (m.candidateEvidence().length() >= 4 && contains(corpus, m.candidateEvidence()))) {
        out.add(m);
      } else {
        out.add(m.withEvidence("NONE", false));
      }
    }
    return out;
  }

  /** Whole-token match, so "java" does not match "javascript" and "c" does not match "cloud". */
  static boolean contains(String normalisedCorpus, String phrase) {
    String p = normalise(phrase);
    if (p.isEmpty()) return false;
    return Pattern.compile("(?<![a-z0-9+#])" + Pattern.quote(p) + "(?![a-z0-9+#])").matcher(normalisedCorpus).find();
  }

  static String normalise(String s) {
    if (s == null) return "";
    return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9+#.\\s/-]", " ").replaceAll("\\s+", " ").strip();
  }

  private static void append(StringBuilder sb, String s) {
    if (s != null && !s.isBlank()) sb.append(s).append(" \n ");
  }
}
