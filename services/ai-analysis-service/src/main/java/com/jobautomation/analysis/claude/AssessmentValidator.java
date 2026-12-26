package com.jobautomation.analysis.claude;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Turns the model's JSON text into an {@link Assessment}. The model is not trusted: the structure, the allowed
 * values and the sizes are checked here, text is cleaned, and anything unexpected is rejected.
 */
public final class AssessmentValidator {

  static final int MAX_REQUIRED = 25;
  static final int MAX_NICE = 15;
  static final int MAX_FLAGS = 6;
  static final int MAX_KEYWORDS = 25;
  static final int MAX_SUMMARY = 1200;

  private static final Set<String> EVIDENCE = Set.of("STRONG", "PARTIAL", "NONE");
  private static final Set<String> SENIORITY = Set.of("UNDER", "MATCH", "OVER");
  private static final Set<String> LOCATION = Set.of("MATCH", "MISMATCH", "UNKNOWN");
  private static final Set<String> CONFIDENCE = Set.of("LOW", "MEDIUM", "HIGH");

  private final JsonMapper json;
  private final int maxFieldChars;

  public AssessmentValidator(JsonMapper json, int maxFieldChars) {
    this.json = json;
    this.maxFieldChars = maxFieldChars;
  }

  public Assessment parse(String text) {
    JsonNode root;
    try {
      root = json.readTree(text == null ? "" : text.strip());
    } catch (RuntimeException e) {
      throw new InvalidResponseException("The model's answer was not valid JSON", e);
    }
    if (root == null || !root.isObject()) {
      throw new InvalidResponseException("The model's answer was not a JSON object");
    }
    String summary = clean(requiredText(root, "summary"), MAX_SUMMARY);
    if (summary.isEmpty()) throw new InvalidResponseException("The assessment has no summary");
    List<Assessment.SkillMatch> required = skills(root, "required_skills", MAX_REQUIRED);
    List<Assessment.SkillMatch> nice = skills(root, "nice_to_have", MAX_NICE);
    String seniority = oneOf(root, "seniority_fit", SENIORITY);
    String location = oneOf(root, "location_fit", LOCATION);
    String confidence = oneOf(root, "confidence", CONFIDENCE);
    JsonNode years = root.path("years_required");
    if (!years.isIntegralNumber()) throw new InvalidResponseException("years_required is not a whole number");
    int yearsRequired = (int) Math.max(0, Math.min(years.asLong(), 40));
    return new Assessment(summary, required, nice, seniority, yearsRequired, location, strings(root, "red_flags", MAX_FLAGS), strings(root, "ats_keywords", MAX_KEYWORDS), confidence);
  }

  private List<Assessment.SkillMatch> skills(JsonNode root, String field, int max) {
    JsonNode array = root.path(field);
    if (!array.isArray()) throw new InvalidResponseException(field + " is not a list");
    List<Assessment.SkillMatch> out = new ArrayList<>();
    for (JsonNode n : array) {
      if (out.size() >= max) break;
      String skill = clean(n.path("skill").asString(""), 100);
      if (skill.isEmpty()) continue;
      String evidence = n.path("evidence").asString("");
      if (!EVIDENCE.contains(evidence)) throw new InvalidResponseException(field + " has an unknown evidence value");
      out.add(new Assessment.SkillMatch(skill, evidence, clean(n.path("candidate_evidence").asString(""), maxFieldChars), true));
    }
    return out;
  }

  private List<String> strings(JsonNode root, String field, int max) {
    JsonNode array = root.path(field);
    if (!array.isArray()) throw new InvalidResponseException(field + " is not a list");
    List<String> out = new ArrayList<>();
    for (JsonNode n : array) {
      if (out.size() >= max) break;
      String s = clean(n.asString(""), maxFieldChars);
      if (!s.isEmpty()) out.add(s);
    }
    return out;
  }

  private static String requiredText(JsonNode root, String field) {
    JsonNode n = root.path(field);
    if (!n.isString()) throw new InvalidResponseException(field + " is missing");
    return n.asString("");
  }

  private static String oneOf(JsonNode root, String field, Set<String> allowed) {
    String v = root.path(field).asString("");
    if (!allowed.contains(v)) throw new InvalidResponseException(field + " has an unexpected value");
    return v;
  }

  /**
   * Plain text only: control characters and angle brackets are removed (so the text can never carry markup into
   * a page or an e-mail), whitespace is collapsed, and the length is capped.
   */
  static String clean(String s, int max) {
    if (s == null) return "";
    String t = s.replaceAll("[\\p{Cntrl}&&[^\\n\\t]]", " ").replace('<', ' ').replace('>', ' ').replaceAll("\\s+", " ").strip();
    return t.length() <= max ? t : t.substring(0, max).strip();
  }
}
