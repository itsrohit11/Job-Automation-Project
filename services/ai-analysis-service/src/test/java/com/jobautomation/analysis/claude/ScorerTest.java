package com.jobautomation.analysis.claude;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class ScorerTest {

  private final Scorer scorer = new Scorer(75, 55);

  private static Assessment.SkillMatch skill(String name, String evidence) {
    return new Assessment.SkillMatch(name, evidence, "", true);
  }

  private static Assessment assessment(List<Assessment.SkillMatch> required, List<Assessment.SkillMatch> nice, String seniority, int years, String location, List<String> flags) {
    return new Assessment("s", required, nice, seniority, years, location, flags, List.of(), "HIGH");
  }

  @Test
  void aFullMatchScoresTheMaximum() {
    var a = assessment(List.of(skill("Java", "STRONG"), skill("Spring", "STRONG")), List.of(skill("Kafka", "STRONG")), "MATCH", 3, "MATCH", List.of());
    var s = scorer.score(a, 5);
    assertThat(s.score()).isEqualTo(100);
    assertThat(s.recommendation()).isEqualTo("STRONG_MATCH");
  }

  @Test
  void missingRequiredSkillsLowerTheScoreAndRecommendSkip() {
    var a = assessment(List.of(skill("Rust", "NONE"), skill("Go", "NONE"), skill("C++", "NONE")), List.of(), "MATCH", 0, "MATCH", List.of());
    var s = scorer.score(a, 5);
    assertThat(s.score()).isEqualTo(5 + 20 + 10);
    assertThat(s.recommendation()).isEqualTo("SKIP");
  }

  @Test
  void partialEvidenceCountsHalf() {
    var a = assessment(List.of(skill("A", "STRONG"), skill("B", "PARTIAL")), List.of(), "MATCH", 0, "MATCH", List.of());
    var s = scorer.score(a, 5);
    // 60*0.75 + 10*0.5 + 20 + 10 = 80
    assertThat(s.score()).isEqualTo(80);
  }

  @Test
  void tooFewYearsReduceTheSeniorityPart() {
    var a = assessment(List.of(skill("A", "STRONG")), List.of(), "MATCH", 10, "MATCH", List.of());
    var s = scorer.score(a, 2);
    // years factor 0.3 (2/10 = 0.2, floor 0.3): 60 + 5 + 6 + 10 = 81
    assertThat(s.score()).isEqualTo(81);
  }

  @Test
  void redFlagsCostFourEachAtMostTwelve() {
    var flags = List.of("a", "b", "c", "d", "e");
    var a = assessment(List.of(skill("A", "STRONG")), List.of(skill("B", "STRONG")), "MATCH", 0, "MATCH", flags);
    assertThat(scorer.score(a, 5).score()).isEqualTo(100 - 12);
  }

  @Test
  void locationMismatchAndUnknown() {
    var base = assessment(List.of(skill("A", "STRONG")), List.of(skill("B", "STRONG")), "MATCH", 0, "MISMATCH", List.of());
    assertThat(scorer.score(base, 5).score()).isEqualTo(90);
    var unknown = assessment(List.of(skill("A", "STRONG")), List.of(skill("B", "STRONG")), "MATCH", 0, "UNKNOWN", List.of());
    assertThat(scorer.score(unknown, 5).score()).isEqualTo(96);
  }

  @Test
  void neverLeavesZeroToHundred() {
    var worst = assessment(List.of(skill("A", "NONE")), List.of(skill("B", "NONE")), "UNDER", 40, "MISMATCH", List.of("1", "2", "3"));
    assertThat(scorer.score(worst, 0).score()).isBetween(0, 100);
  }

  @Test
  void thresholdsAreConfigurable() {
    var a = assessment(List.of(skill("A", "STRONG")), List.of(), "MATCH", 0, "MATCH", List.of());
    int score = scorer.score(a, 5).score(); // 60 + 5 + 20 + 10 = 95
    assertThat(score).isEqualTo(95);
    assertThat(new Scorer(96, 50).score(a, 5).recommendation()).isEqualTo("CONSIDER");
    assertThat(new Scorer(99, 96).score(a, 5).recommendation()).isEqualTo("SKIP");
  }

  @Test
  void unverifiedClaimsAreReported() {
    var a = assessment(List.of(new Assessment.SkillMatch("Java", "NONE", "", false)), List.of(), "MATCH", 0, "MATCH", List.of());
    assertThat(scorer.score(a, 5).breakdown()).containsEntry("unverifiedClaims", 1L);
  }
}
