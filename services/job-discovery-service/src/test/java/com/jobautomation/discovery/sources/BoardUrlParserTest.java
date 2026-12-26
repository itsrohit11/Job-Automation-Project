package com.jobautomation.discovery.sources;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class BoardUrlParserTest {

  @Test
  void recognisesGreenhouseAddresses() {
    assertThat(BoardUrlParser.parse("https://boards.greenhouse.io/stripe")).contains(new BoardUrlParser.Board(SourceType.GREENHOUSE, "stripe"));
    assertThat(BoardUrlParser.parse("https://job-boards.greenhouse.io/stripe/jobs/123456")).contains(new BoardUrlParser.Board(SourceType.GREENHOUSE, "stripe"));
    assertThat(BoardUrlParser.parse("boards.greenhouse.io/embed/job_board?for=acme")).contains(new BoardUrlParser.Board(SourceType.GREENHOUSE, "acme"));
    assertThat(BoardUrlParser.parse("  https://BOARDS.greenhouse.io/Stripe/  ")).contains(new BoardUrlParser.Board(SourceType.GREENHOUSE, "Stripe"));
  }

  @Test
  void recognisesLeverAddresses() {
    assertThat(BoardUrlParser.parse("https://jobs.lever.co/spotify")).contains(new BoardUrlParser.Board(SourceType.LEVER, "spotify"));
    assertThat(BoardUrlParser.parse("https://jobs.lever.co/spotify/2a55d6c9-c564-443a-be3e-a3851db5a93b/apply")).contains(new BoardUrlParser.Board(SourceType.LEVER, "spotify"));
    assertThat(BoardUrlParser.parse("https://jobs.eu.lever.co/acme")).contains(new BoardUrlParser.Board(SourceType.LEVER_EU, "acme"));
  }

  @Test
  void recognisesWorkdayCareerSitesAndSkipsTheLanguagePart() {
    var nvidia = new BoardUrlParser.Board(SourceType.WORKDAY, "nvidia:wd5:NVIDIAExternalCareerSite");
    assertThat(BoardUrlParser.parse("https://nvidia.wd5.myworkdayjobs.com/NVIDIAExternalCareerSite")).contains(nvidia);
    assertThat(BoardUrlParser.parse("https://nvidia.wd5.myworkdayjobs.com/en-US/NVIDIAExternalCareerSite/job/India-Pune/Engineer_JR1")).contains(nvidia);
    assertThat(BoardUrlParser.parse("https://ms.wd5.myworkdayjobs.com/External")).contains(new BoardUrlParser.Board(SourceType.WORKDAY, "ms:wd5:External"));
    assertThat(BoardUrlParser.parse("broadcom.wd1.myworkdayjobs.com/External_Career")).contains(new BoardUrlParser.Board(SourceType.WORKDAY, "broadcom:wd1:External_Career"));
    assertThat(BoardUrlParser.parse("https://nvidia.wd5.myworkdayjobs.com/")).isEmpty();
    assertThat(BoardUrlParser.parse("https://nvidia.wd5.myworkdayjobs.com.evil.example/Site")).isEmpty();
    assertThat(BoardUrlParser.parse("https://evil.example/nvidia.wd5.myworkdayjobs.com/Site")).isEmpty();
  }

  @Test
  void rejectsEverythingElse() {
    assertThat(BoardUrlParser.parse("https://www.linkedin.com/company/stripe/jobs")).isEmpty();
    assertThat(BoardUrlParser.parse("https://boards.greenhouse.io/")).isEmpty();
    assertThat(BoardUrlParser.parse("https://evil.example/boards.greenhouse.io/stripe")).isEmpty();
    assertThat(BoardUrlParser.parse("not a url at all")).isEmpty();
    assertThat(BoardUrlParser.parse("")).isEmpty();
    assertThat(BoardUrlParser.parse(null)).isEmpty();
  }
}
