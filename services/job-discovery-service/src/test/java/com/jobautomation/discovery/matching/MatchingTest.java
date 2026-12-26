package com.jobautomation.discovery.matching;

import static org.assertj.core.api.Assertions.assertThat;

import com.jobautomation.discovery.sources.RawJob;
import com.jobautomation.discovery.sources.WorkMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class MatchingTest {

  private static final Instant NOW = Instant.parse("2026-11-04T00:00:00Z");

  private static RawJob job(String title, String location, WorkMode mode, Instant updated, Instant posted, String description) {
    return new RawJob("1", title, location, null, null, mode, "https://example.com/1", updated, posted, description);
  }

  private static SearchCriteria criteria(List<String> roles) {
    return new SearchCriteria(roles, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), null);
  }

  // ---- titles ------------------------------------------------------------------------------------------
  @Test
  void roleMatchesWhenAllItsMeaningfulWordsAreInTheTitle() {
    List<String> roles = List.of("Java Developer", "Backend Engineer");
    assertThat(TitleMatcher.match("Senior Java Engineer", roles)).contains("Java Developer");
    assertThat(TitleMatcher.match("Software Engineer, Backend", roles)).contains("Backend Engineer");
    assertThat(TitleMatcher.match("Backend Developer (Java)", roles)).isPresent();
    assertThat(TitleMatcher.match("Frontend Engineer", roles)).isEmpty();
    assertThat(TitleMatcher.match("Java Sales Manager", roles)).isEmpty(); // "engineer" is missing
  }

  @Test
  void developerEngineerAndProgrammerAreTheSameWord() {
    assertThat(TitleMatcher.match("Java Programmer", List.of("Java Developer"))).isPresent();
    assertThat(TitleMatcher.match("Java Engineer", List.of("Java Developer"))).isPresent();
    assertThat(TitleMatcher.match("Java Developer", List.of("Java Engineer"))).isPresent();
  }

  @Test
  void sdeIsExpandedAndLevelsAreIgnored() {
    List<String> roles = List.of("SDE II");
    assertThat(TitleMatcher.match("Software Development Engineer II", roles)).isPresent();
    assertThat(TitleMatcher.match("Software Engineer III", roles)).isPresent();
    assertThat(TitleMatcher.match("SDE I", roles)).isPresent();
    assertThat(TitleMatcher.match("Data Engineer", roles)).isEmpty();
  }

  @Test
  void aManagerOfEngineersIsNotAnEngineer() {
    assertThat(TitleMatcher.match("Software Engineering Manager", List.of("Software Engineer"))).isEmpty();
    assertThat(TitleMatcher.match("Staff Software Engineer, Platform", List.of("Software Engineer"))).isPresent();
  }

  @Test
  void theMostSpecificMatchingRoleIsReported() {
    assertThat(TitleMatcher.match("Senior Java Backend Engineer", List.of("Backend Engineer", "Java Backend Developer"))).contains("Java Backend Developer");
  }

  @Test
  void aRoleWithNoMeaningfulWordsMatchesNothing() {
    assertThat(TitleMatcher.match("Senior Engineer", List.of("II"))).isEmpty();
  }

  // ---- locations ---------------------------------------------------------------------------------------
  @Test
  void locationWishesNeedAllTheirWords() {
    assertThat(LocationMatcher.matches("Mumbai, Maharashtra, India", WorkMode.UNKNOWN, List.of("Mumbai"))).isTrue();
    assertThat(LocationMatcher.matches("Bengaluru, India", WorkMode.UNKNOWN, List.of("India"))).isTrue();
    assertThat(LocationMatcher.matches("Remote - India", WorkMode.REMOTE, List.of("Remote India"))).isTrue();
    assertThat(LocationMatcher.matches("Remote - USA", WorkMode.REMOTE, List.of("Remote India"))).isFalse();
    assertThat(LocationMatcher.matches("Pune", WorkMode.UNKNOWN, List.of("Mumbai"))).isFalse();
    assertThat(LocationMatcher.matches(null, WorkMode.UNKNOWN, List.of("Mumbai"))).isFalse();
    assertThat(LocationMatcher.matches("Anywhere", WorkMode.UNKNOWN, List.of())).isTrue();
  }

  @Test
  void aRemoteJobCountsAsContainingTheWordRemote() {
    assertThat(LocationMatcher.matches("India", WorkMode.REMOTE, List.of("Remote India"))).isTrue();
    assertThat(LocationMatcher.matches("India", WorkMode.ONSITE, List.of("Remote India"))).isFalse();
  }

  @Test
  void workModeWishesNeverDropAJobWhoseModeIsUnknown() {
    assertThat(LocationMatcher.workModeAllowed(WorkMode.UNKNOWN, List.of("REMOTE"))).isTrue();
    assertThat(LocationMatcher.workModeAllowed(WorkMode.ONSITE, List.of("REMOTE", "HYBRID"))).isFalse();
    assertThat(LocationMatcher.workModeAllowed(WorkMode.HYBRID, List.of("remote", "hybrid"))).isTrue();
    assertThat(LocationMatcher.workModeAllowed(WorkMode.ONSITE, List.of())).isTrue();
  }

  // ---- text --------------------------------------------------------------------------------------------
  @Test
  void termsMatchAsWholeWords() {
    assertThat(Text.containsTerm("Senior Java Developer", "java")).isTrue();
    assertThat(Text.containsTerm("We use JavaScript", "java")).isFalse();
    assertThat(Text.containsTerm("Java/Kotlin", "Kotlin")).isTrue();
    assertThat(Text.containsTerm("experience with C++ and Rust", "c++")).isTrue();
    assertThat(Text.containsTerm("Spring Boot services", "spring boot")).isTrue();
    assertThat(Text.containsTerm("Intern", "intern")).isTrue();
    assertThat(Text.containsTerm("International", "intern")).isFalse();
  }

  // ---- stage 1 -----------------------------------------------------------------------------------------
  @Test
  void stageOneReportsTheFirstReasonForRejecting() {
    var c = new SearchCriteria(List.of("Java Developer"), List.of("Mumbai"), List.of("HYBRID"), List.of(), List.of(), List.of("Acme"), List.of("Intern"), List.of("unpaid"), 30);
    var f = new JobFilter(c);
    Instant recent = NOW.minus(2, ChronoUnit.DAYS);

    assertThat(f.screen(job("Java Developer", "Mumbai", WorkMode.HYBRID, recent, null, null), "Globex", NOW)).isEmpty();
    assertThat(f.screen(job("Java Developer", "Mumbai", WorkMode.HYBRID, recent, null, null), "ACME", NOW)).contains(Rejection.EXCLUDED_COMPANY);
    assertThat(f.screen(job("Cook", "Mumbai", WorkMode.HYBRID, recent, null, null), "Globex", NOW)).contains(Rejection.ROLE);
    assertThat(f.screen(job("Java Developer Intern", "Mumbai", WorkMode.HYBRID, recent, null, null), "Globex", NOW)).contains(Rejection.EXCLUDED_TITLE);
    assertThat(f.screen(job("Java Developer (unpaid)", "Mumbai", WorkMode.HYBRID, recent, null, null), "Globex", NOW)).contains(Rejection.EXCLUDED_KEYWORD);
    assertThat(f.screen(job("Java Developer", "Delhi", WorkMode.HYBRID, recent, null, null), "Globex", NOW)).contains(Rejection.LOCATION);
    assertThat(f.screen(job("Java Developer", "Mumbai", WorkMode.ONSITE, recent, null, null), "Globex", NOW)).contains(Rejection.WORK_MODE);
    assertThat(f.screen(job("Java Developer", "Mumbai", WorkMode.HYBRID, NOW.minus(90, ChronoUnit.DAYS), null, null), "Globex", NOW)).contains(Rejection.TOO_OLD);
  }

  @Test
  void aJobWithoutADateIsNotDroppedForAge() {
    var f = new JobFilter(new SearchCriteria(List.of("Java Developer"), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), 7));
    assertThat(f.screen(job("Java Developer", null, WorkMode.UNKNOWN, null, null, null), "X", NOW)).isEmpty();
  }

  // ---- stage 2 -----------------------------------------------------------------------------------------
  @Test
  void stageTwoNeedsAtLeastOneRequiredSkillAndRecordsOptionalOnes() {
    var c = new SearchCriteria(List.of("Java Developer"), List.of(), List.of(), List.of("Java", "Spring Boot"), List.of("Docker", "Kafka"), List.of(), List.of(), List.of(), null);
    var f = new JobFilter(c);

    var ok = f.screenWithDescription(job("Java Developer", "x", WorkMode.UNKNOWN, null, null, "We use Java, Docker and AWS."), NOW);
    assertThat(ok.isAccepted()).isTrue();
    assertThat(ok.match().skills()).containsExactly("Java", "Docker");
    assertThat(ok.match().role()).isEqualTo("Java Developer");

    // the title counts as "asking for" a skill too
    assertThat(f.screenWithDescription(job("Java Developer", "x", WorkMode.UNKNOWN, null, null, "A role about sales."), NOW).isAccepted()).isTrue();

    var backend = new JobFilter(new SearchCriteria(List.of("Backend Engineer"), List.of(), List.of(), List.of("Java", "Spring Boot"), List.of(), List.of(), List.of(), List.of(), null));
    var missing = backend.screenWithDescription(job("Backend Engineer", "x", WorkMode.UNKNOWN, null, null, "Python and Go only."), NOW);
    assertThat(missing.rejection()).isEqualTo(Rejection.MISSING_SKILL);
  }

  @Test
  void noRequiredSkillsMeansNoSkillFilter() {
    var f = new JobFilter(criteria(List.of("Java Developer")));
    assertThat(f.screenWithDescription(job("Java Developer", "x", WorkMode.UNKNOWN, null, null, "anything"), NOW).isAccepted()).isTrue();
  }

  @Test
  void stageTwoAppliesKeywordExclusionsToTheDescriptionAndTheStrictPostedDate() {
    var c = new SearchCriteria(List.of("Java Developer"), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of("clearance required"), 14);
    var f = new JobFilter(c);
    assertThat(f.screenWithDescription(job("Java Developer", "x", WorkMode.UNKNOWN, null, null, "Security Clearance Required."), NOW).rejection()).isEqualTo(Rejection.EXCLUDED_KEYWORD);
    assertThat(f.screenWithDescription(job("Java Developer", "x", WorkMode.UNKNOWN, null, NOW.minus(60, ChronoUnit.DAYS), "fine"), NOW).rejection()).isEqualTo(Rejection.TOO_OLD);
  }

  // ---- fingerprints ------------------------------------------------------------------------------------
  @Test
  void theSameJobHasTheSameFingerprintWhateverTheSpellingOrId() {
    String a = Fingerprints.of("Acme Corp", "Senior Java Developer", "Mumbai, India");
    assertThat(Fingerprints.of("ACME  corp", "senior java developer!", "mumbai india")).isEqualTo(a);
    assertThat(Fingerprints.of("Acme Corp", "Senior Java Developer", "Pune, India")).isNotEqualTo(a);
    assertThat(a).hasSize(64);
    assertThat(Optional.of(Fingerprints.of("é", "t", null))).isPresent();
  }
}
