package com.jobautomation.discovery.matching;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/** Small text helpers shared by the matchers. */
public final class Text {

  private static final Map<String, Pattern> TERM_PATTERNS = new ConcurrentHashMap<>();

  private Text() {}

  /** Lower case, accents removed, anything that is not a letter, digit, '+' or '#' turned into a space. */
  public static String normalize(String s) {
    if (s == null) return "";
    String decomposed = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
    return decomposed.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}+#]+", " ").strip();
  }

  public static List<String> tokens(String s) {
    String n = normalize(s);
    return n.isEmpty() ? List.of() : new ArrayList<>(List.of(n.split(" ")));
  }

  /**
   * True when {@code term} appears in {@code text} as a whole word or phrase, ignoring case: "java" matches
   * "Senior Java Developer" and "Java/Kotlin" but not "JavaScript"; "c++" and ".net" work as well.
   */
  public static boolean containsTerm(String text, String term) {
    if (text == null || term == null || term.isBlank()) return false;
    Pattern p =
        TERM_PATTERNS.computeIfAbsent(
            term.strip(),
            t -> Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(t) + "(?![\\p{L}\\p{N}])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE));
    return p.matcher(text).find();
  }
}
