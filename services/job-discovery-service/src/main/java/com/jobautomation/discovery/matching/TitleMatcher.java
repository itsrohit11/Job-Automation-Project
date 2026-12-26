package com.jobautomation.discovery.matching;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Decides whether a job title is one of the roles you search for. This is a keyword heuristic, not understanding:
 * a role matches when ALL of its meaningful words appear in the title, after treating developer / programmer /
 * engineer as the same word, expanding SDE and SWE, and ignoring levels (I, II, Senior ...) and filler words.
 * The AI scoring of Phase 4 judges the real fit; this only keeps clearly unrelated jobs out.
 *
 * <p>Examples: role "Java Developer" matches "Senior Java Engineer" and "Backend Engineer (Java)";
 * role "Software Engineer" matches "Software Development Engineer II" but not "Software Engineering Manager".
 */
public final class TitleMatcher {

  private static final Map<String, List<String>> SYNONYMS =
      Map.of(
          "developer", List.of("engineer"),
          "programmer", List.of("engineer"),
          "dev", List.of("engineer"),
          "sde", List.of("software", "engineer"),
          "swe", List.of("software", "engineer"),
          "development", List.of());
  private static final Set<String> FILLER = Set.of("and", "of", "the", "for", "a", "an", "in", "at", "to", "with");
  private static final Set<String> LEVELS = Set.of("i", "ii", "iii", "iv", "v", "1", "2", "3", "4", "5", "senior", "sr", "junior", "jr", "lead", "staff", "principal");

  private TitleMatcher() {}

  static Set<String> canonicalTokens(String text) {
    Set<String> out = new HashSet<>();
    for (String t : Text.tokens(text)) {
      if (FILLER.contains(t)) continue;
      out.addAll(SYNONYMS.getOrDefault(t, List.of(t)));
    }
    return out;
  }

  /** The tokens a job title must contain for this role (levels removed). Empty when the role says nothing useful. */
  static Set<String> roleTokens(String role) {
    Set<String> tokens = canonicalTokens(role);
    tokens.removeAll(LEVELS);
    return tokens;
  }

  /** @return the role that matched (the most specific one if several do), or empty */
  public static Optional<String> match(String jobTitle, List<String> roles) {
    Set<String> title = canonicalTokens(jobTitle);
    String best = null;
    int bestSize = -1;
    for (String role : roles) {
      Set<String> needed = roleTokens(role);
      if (needed.isEmpty()) continue;
      if (title.containsAll(needed) && needed.size() > bestSize) {
        best = role;
        bestSize = needed.size();
      }
    }
    return Optional.ofNullable(best);
  }
}
