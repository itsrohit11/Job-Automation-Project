package com.jobautomation.analysis.claude;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class AssessmentValidatorTest {

  private final JsonMapper json = JsonMapper.builder().build();
  private final AssessmentValidator validator = new AssessmentValidator(json, 400);

  static final String VALID =
      """
      {"summary":"Backend role at a fintech. Good fit.",
       "required_skills":[{"skill":"Java","evidence":"STRONG","candidate_evidence":"Java expert"},{"skill":"Kafka","evidence":"NONE","candidate_evidence":""}],
       "nice_to_have":[{"skill":"AWS","evidence":"PARTIAL","candidate_evidence":"cloud"}],
       "seniority_fit":"MATCH","years_required":3,"location_fit":"UNKNOWN",
       "red_flags":["Fixed-term contract"],"ats_keywords":["Java","Spring Boot"],"confidence":"HIGH"}
      """;

  @Test
  void parsesAValidAssessment() {
    Assessment a = validator.parse(VALID);
    assertThat(a.requiredSkills()).hasSize(2);
    assertThat(a.requiredSkills().get(0).evidence()).isEqualTo("STRONG");
    assertThat(a.yearsRequired()).isEqualTo(3);
    assertThat(a.seniorityFit()).isEqualTo("MATCH");
    assertThat(a.atsKeywords()).containsExactly("Java", "Spring Boot");
  }

  @Test
  void rejectsGarbageAndWrongShapes() {
    assertThatThrownBy(() -> validator.parse("not json")).isInstanceOf(InvalidResponseException.class);
    assertThatThrownBy(() -> validator.parse("[1,2]")).isInstanceOf(InvalidResponseException.class);
    assertThatThrownBy(() -> validator.parse("")).isInstanceOf(InvalidResponseException.class);
    assertThatThrownBy(() -> validator.parse("{}")).isInstanceOf(InvalidResponseException.class);
  }

  @Test
  void rejectsValuesOutsideTheAllowedSets() {
    assertThatThrownBy(() -> validator.parse(VALID.replace("\"MATCH\",\"years_required\"", "\"PERFECT\",\"years_required\""))).isInstanceOf(InvalidResponseException.class).hasMessageContaining("seniority_fit");
    assertThatThrownBy(() -> validator.parse(VALID.replace("\"STRONG\"", "\"AMAZING\""))).isInstanceOf(InvalidResponseException.class);
    assertThatThrownBy(() -> validator.parse(VALID.replace("\"years_required\":3", "\"years_required\":\"three\""))).isInstanceOf(InvalidResponseException.class);
  }

  @Test
  void stripsMarkupAndControlCharacters() {
    String text = VALID.replace("Fixed-term contract", "<script>alert(1)</script> bad\\u0007 text");
    Assessment a = validator.parse(text);
    assertThat(a.redFlags().get(0)).doesNotContain("<").doesNotContain(">").doesNotContain("\u0007");
  }

  @Test
  void capsLengthsAndCounts() {
    StringBuilder skills = new StringBuilder();
    for (int i = 0; i < 40; i++) skills.append(i > 0 ? "," : "").append("{\"skill\":\"S").append(i).append("\",\"evidence\":\"NONE\",\"candidate_evidence\":\"\"}");
    String text = VALID.replaceFirst("\"required_skills\":\\[.*?\\],\\s*\"nice_to_have\"", "\"required_skills\":[" + skills + "],\"nice_to_have\"");
    assertThat(validator.parse(text).requiredSkills()).hasSize(AssessmentValidator.MAX_REQUIRED);
    String longFlag = VALID.replace("Fixed-term contract", "x".repeat(2000));
    assertThat(validator.parse(longFlag).redFlags().get(0)).hasSizeLessThanOrEqualTo(400);
  }

  @Test
  void clampsYears() {
    assertThat(validator.parse(VALID.replace("\"years_required\":3", "\"years_required\":-5")).yearsRequired()).isZero();
    assertThat(validator.parse(VALID.replace("\"years_required\":3", "\"years_required\":900")).yearsRequired()).isEqualTo(40);
  }
}
