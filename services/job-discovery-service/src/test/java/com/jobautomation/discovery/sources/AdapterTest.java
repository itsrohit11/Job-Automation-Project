package com.jobautomation.discovery.sources;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class AdapterTest {

  private final JsonMapper json = JsonMapper.builder().build();

  /** Fake network: answers from a map and records the URLs that were requested. */
  static final class FakeFetcher implements BoardFetcher {
    final Map<String, String> answers;
    final List<String> requested = new ArrayList<>();

    FakeFetcher(Map<String, String> answers) {
      this.answers = answers;
    }

    @Override
    public byte[] get(String url) {
      requested.add(url);
      String body = answers.get(url);
      if (body == null) throw new SourceException(SourceException.Kind.NOT_FOUND, "The board was not found (HTTP 404)");
      return body.getBytes(StandardCharsets.UTF_8);
    }
  }

  private static final String GREENHOUSE_LIST =
      """
      {"jobs":[
        {"id":8172508,"title":"Backend Engineer, Payments","updated_at":"2026-10-29T10:42:09-04:00","location":{"name":"Remote - India"},"absolute_url":"https://example.com/jobs/8172508"},
        {"id":2,"title":"Account Executive","updated_at":"2026-10-01T00:00:00Z","location":{"name":"Dublin"},"absolute_url":"https://example.com/jobs/2"},
        {"id":3,"title":"","updated_at":"2026-10-01T00:00:00Z","absolute_url":"https://example.com/jobs/3"},
        {"title":"No id","absolute_url":"https://example.com/jobs/x"}
      ],"meta":{"total":4}}
      """;

  private static final String GREENHOUSE_DETAIL =
      """
      {"id":8172508,"title":"Backend Engineer, Payments","first_published":"2026-10-20T09:00:00-04:00",
       "departments":[{"id":1,"name":"Engineering"}],
       "content":"&lt;h2&gt;About the role&lt;/h2&gt;&lt;p&gt;You will build &amp;amp; run Java services.&lt;/p&gt;&lt;ul&gt;&lt;li&gt;Spring Boot&lt;/li&gt;&lt;li&gt;MySQL&lt;/li&gt;&lt;/ul&gt;&lt;script&gt;alert(1)&lt;/script&gt;"}
      """;

  @Test
  void greenhouseListSkipsPostingsItCannotIdentifyAndReadsDatesAndWorkMode() {
    var fetcher = new FakeFetcher(Map.of(GreenhouseAdapter.DEFAULT_BASE + "acme/jobs", GREENHOUSE_LIST));
    var jobs = new GreenhouseAdapter(fetcher, json, GreenhouseAdapter.DEFAULT_BASE).list("acme");

    assertThat(jobs).hasSize(2);
    RawJob first = jobs.get(0);
    assertThat(first.externalId()).isEqualTo("8172508");
    assertThat(first.title()).isEqualTo("Backend Engineer, Payments");
    assertThat(first.location()).isEqualTo("Remote - India");
    assertThat(first.workMode()).isEqualTo(WorkMode.REMOTE);
    assertThat(first.updatedAt()).isEqualTo(Instant.parse("2026-10-29T14:42:09Z"));
    assertThat(first.descriptionText()).isNull();
    assertThat(jobs.get(1).workMode()).isEqualTo(WorkMode.UNKNOWN);
    assertThat(fetcher.requested).containsExactly("https://boards-api.greenhouse.io/v1/boards/acme/jobs");
  }

  @Test
  void greenhouseEnrichTurnsEscapedHtmlIntoPlainTextAndKeepsNoMarkupOrScripts() {
    var fetcher = new FakeFetcher(Map.of(GreenhouseAdapter.DEFAULT_BASE + "acme/jobs", GREENHOUSE_LIST, GreenhouseAdapter.DEFAULT_BASE + "acme/jobs/8172508", GREENHOUSE_DETAIL));
    var adapter = new GreenhouseAdapter(fetcher, json, GreenhouseAdapter.DEFAULT_BASE);
    RawJob enriched = adapter.enrich("acme", adapter.list("acme").get(0));

    assertThat(enriched.department()).isEqualTo("Engineering");
    assertThat(enriched.postedAt()).isEqualTo(Instant.parse("2026-10-20T13:00:00Z"));
    assertThat(enriched.descriptionText()).contains("About the role").contains("You will build & run Java services.").contains("• Spring Boot").contains("• MySQL");
    assertThat(enriched.descriptionText()).doesNotContain("<").doesNotContain(">").doesNotContain("&amp;");
    assertThat(enriched.title()).isEqualTo("Backend Engineer, Payments"); // everything else is untouched
  }

  @Test
  void unknownBoardIsReportedAsNotFound() {
    var adapter = new GreenhouseAdapter(new FakeFetcher(Map.of()), json, GreenhouseAdapter.DEFAULT_BASE);
    assertThatThrownBy(() -> adapter.list("nope")).isInstanceOfSatisfying(SourceException.class, e -> assertThat(e.kind()).isEqualTo(SourceException.Kind.NOT_FOUND));
  }

  @Test
  void anAnswerThatIsNotTheDocumentedShapeIsABadResponse() {
    var gh = new GreenhouseAdapter(new FakeFetcher(Map.of(GreenhouseAdapter.DEFAULT_BASE + "a/jobs", "{\"oops\":true}", GreenhouseAdapter.DEFAULT_BASE + "b/jobs", "<html>nope</html>")), json, GreenhouseAdapter.DEFAULT_BASE);
    assertThatThrownBy(() -> gh.list("a")).isInstanceOfSatisfying(SourceException.class, e -> assertThat(e.kind()).isEqualTo(SourceException.Kind.BAD_RESPONSE));
    assertThatThrownBy(() -> gh.list("b")).isInstanceOfSatisfying(SourceException.class, e -> assertThat(e.kind()).isEqualTo(SourceException.Kind.BAD_RESPONSE));
  }

  private static final String LEVER_LIST =
      """
      [{"id":"2a55","text":"Java Developer","createdAt":1792767640768,"hostedUrl":"https://jobs.lever.co/acme/2a55","workplaceType":"hybrid",
        "categories":{"location":"Mumbai","allLocations":["Mumbai","Pune"],"department":"Engineering","team":"Platform","commitment":"Full-time"},
        "descriptionPlain":"Build Java services.","lists":[{"text":"Requirements","content":"<li>Spring Boot</li><li>SQL</li>"}],"additionalPlain":"Equal opportunity."},
       {"id":"x","text":"Designer","hostedUrl":"https://jobs.lever.co/acme/x","categories":{"location":"Remote"},"workplaceType":"remote","descriptionPlain":"Design."},
       {"id":"bad","text":"","hostedUrl":"https://jobs.lever.co/acme/bad"}]
      """;

  @Test
  void leverListCarriesTheDescriptionAndNeedsNoSecondCall() {
    var fetcher = new FakeFetcher(Map.of("https://api.lever.co/v0/postings/acme?mode=json", LEVER_LIST));
    var adapter = new LeverAdapter(SourceType.LEVER, "https://api.lever.co/v0/postings/", fetcher, json);
    var jobs = adapter.list("acme");

    assertThat(adapter.listIncludesDescription()).isTrue();
    assertThat(jobs).hasSize(2);
    RawJob j = jobs.get(0);
    assertThat(j.workMode()).isEqualTo(WorkMode.HYBRID);
    assertThat(j.location()).isEqualTo("Mumbai; Pune");
    assertThat(j.department()).isEqualTo("Engineering");
    assertThat(j.employmentType()).isEqualTo("Full-time");
    assertThat(j.postedAt()).isEqualTo(Instant.ofEpochMilli(1792767640768L));
    assertThat(j.descriptionText()).contains("Build Java services.").contains("Requirements").contains("• Spring Boot").contains("Equal opportunity.");
    assertThat(adapter.enrich("acme", j)).isSameAs(j);
    assertThat(jobs.get(1).workMode()).isEqualTo(WorkMode.REMOTE);
  }

  @Test
  void leverEuUsesTheEuHost() {
    var fetcher = new FakeFetcher(Map.of("https://api.eu.lever.co/v0/postings/acme?mode=json", "[]"));
    assertThat(new LeverAdapter(SourceType.LEVER_EU, "https://api.eu.lever.co/v0/postings/", fetcher, json).list("acme")).isEmpty();
    assertThat(fetcher.requested).containsExactly("https://api.eu.lever.co/v0/postings/acme?mode=json");
  }

  @Test
  void boardNamesAreValidatedBeforeAnyUrlIsBuilt() {
    var adapter = new GreenhouseAdapter(new FakeFetcher(Map.of()), json, GreenhouseAdapter.DEFAULT_BASE);
    assertThat(adapter.isValidBoardToken("stripe")).isTrue();
    assertThat(adapter.isValidBoardToken("my-company_2.0")).isTrue();
    for (String bad : new String[] {"", "../etc/passwd", "a/b", "a b", "evil.com/x?y=", "-leading", "x".repeat(101), null}) {
      assertThat(adapter.isValidBoardToken(bad)).as(String.valueOf(bad)).isFalse();
    }
  }

  @Test
  void htmlTextHandlesPlainAndEmptyInput() {
    assertThat(HtmlText.toPlainText("<p>Hello&nbsp;<b>world</b></p><p>Next</p>")).isEqualTo("Hello world\n\nNext");
    assertThat(HtmlText.toPlainText("<ul><li>One</li><li>Two</li></ul>")).isEqualTo("• One\n• Two");
    assertThat(HtmlText.toPlainText("  ")).isNull();
    assertThat(HtmlText.toPlainText(null)).isNull();
    assertThat(HtmlText.fromEscapedHtml(null)).isNull();
  }
}
