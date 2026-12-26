package com.jobautomation.analysis.claude;

import static org.assertj.core.api.Assertions.assertThat;

import com.jobautomation.analysis.application.ProfileClient;
import java.util.List;
import org.junit.jupiter.api.Test;

class SkillEvidenceCheckerTest {

  private static ProfileClient.AnalysisProfile profile() {
    return new ProfileClient.AnalysisProfile(
        "Backend engineer",
        "Builds services",
        "India",
        4.0,
        List.of(new ProfileClient.AnalysisSkill("Java", "LANGUAGE", "EXPERT", 4.0), new ProfileClient.AnalysisSkill("Spring Boot", "FRAMEWORK", "ADVANCED", 3.0), new ProfileClient.AnalysisSkill("C++", "LANGUAGE", "BEGINNER", 1.0)),
        List.of(new ProfileClient.AnalysisRole("Software Engineer", "Acme", "2021-01-01", null, true, "Java, MySQL, RabbitMQ", List.of("Cut API latency by 40% using Redis caching"))));
  }

  private static Assessment with(Assessment.SkillMatch... skills) {
    return new Assessment("s", List.of(skills), List.of(), "MATCH", 0, "MATCH", List.of(), List.of(), "HIGH");
  }

  @Test
  void keepsClaimsTheProfileSupports() {
    String corpus = SkillEvidenceChecker.corpus(profile());
    var out = SkillEvidenceChecker.verify(with(new Assessment.SkillMatch("Java", "STRONG", "Java", true), new Assessment.SkillMatch("RabbitMQ", "PARTIAL", "RabbitMQ", true)), corpus);
    assertThat(out.requiredSkills()).extracting(Assessment.SkillMatch::evidence).containsExactly("STRONG", "PARTIAL");
  }

  @Test
  void downgradesASkillTheProfileDoesNotMention() {
    String corpus = SkillEvidenceChecker.corpus(profile());
    var out = SkillEvidenceChecker.verify(with(new Assessment.SkillMatch("Kubernetes", "STRONG", "ran clusters", true)), corpus);
    assertThat(out.requiredSkills().get(0).evidence()).isEqualTo("NONE");
    assertThat(out.requiredSkills().get(0).verified()).isFalse();
  }

  @Test
  void javaDoesNotMatchJavascriptAndCDoesNotMatchCloud() {
    String corpus = SkillEvidenceChecker.normalise("JavaScript cloud typescript");
    assertThat(SkillEvidenceChecker.contains(corpus, "Java")).isFalse();
    assertThat(SkillEvidenceChecker.contains(corpus, "C")).isFalse();
    assertThat(SkillEvidenceChecker.contains(SkillEvidenceChecker.normalise("C++ and Go"), "C++")).isTrue();
    assertThat(SkillEvidenceChecker.contains(SkillEvidenceChecker.normalise("C++ and Go"), "C")).isFalse();
  }

  @Test
  void anAcceptedQuoteCanVouchForADifferentlyNamedSkill() {
    String corpus = SkillEvidenceChecker.corpus(profile());
    var out = SkillEvidenceChecker.verify(with(new Assessment.SkillMatch("Caching", "STRONG", "Redis caching", true)), corpus);
    assertThat(out.requiredSkills().get(0).evidence()).isEqualTo("STRONG");
  }

  @Test
  void noneStaysNone() {
    var out = SkillEvidenceChecker.verify(with(new Assessment.SkillMatch("Rust", "NONE", "", true)), SkillEvidenceChecker.corpus(profile()));
    assertThat(out.requiredSkills().get(0).verified()).isTrue();
  }
}
