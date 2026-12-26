package com.jobautomation.analysis.claude;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * JSON Schema of the assessment Claude must return (structured outputs). Every property is required and no extra
 * properties are allowed. Structured outputs do not support min/max/length keywords, so lengths and ranges are
 * enforced in {@link AssessmentValidator}.
 */
public final class AnalysisSchema {

  private AnalysisSchema() {}

  private static final String SKILL_MATCH =
      """
      {
        "type": "object",
        "properties": {
          "skill": {"type": "string"},
          "evidence": {"type": "string", "enum": ["STRONG", "PARTIAL", "NONE"]},
          "candidate_evidence": {"type": "string"}
        },
        "required": ["skill", "evidence", "candidate_evidence"],
        "additionalProperties": false
      }
      """;

  private static final String SCHEMA =
      """
      {
        "type": "object",
        "properties": {
          "summary": {"type": "string"},
          "required_skills": {"type": "array", "items": %s},
          "nice_to_have": {"type": "array", "items": %s},
          "seniority_fit": {"type": "string", "enum": ["UNDER", "MATCH", "OVER"]},
          "years_required": {"type": "integer"},
          "location_fit": {"type": "string", "enum": ["MATCH", "MISMATCH", "UNKNOWN"]},
          "red_flags": {"type": "array", "items": {"type": "string"}},
          "ats_keywords": {"type": "array", "items": {"type": "string"}},
          "confidence": {"type": "string", "enum": ["LOW", "MEDIUM", "HIGH"]}
        },
        "required": ["summary", "required_skills", "nice_to_have", "seniority_fit", "years_required", "location_fit", "red_flags", "ats_keywords", "confidence"],
        "additionalProperties": false
      }
      """
          .formatted(SKILL_MATCH, SKILL_MATCH);

  public static JsonNode schema(JsonMapper json) {
    return json.readTree(SCHEMA);
  }
}
