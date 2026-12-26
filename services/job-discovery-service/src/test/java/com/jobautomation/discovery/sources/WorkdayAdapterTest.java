package com.jobautomation.discovery.sources;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Uses the shapes of real Workday answers (checked against the live career sites of Nvidia and Morgan Stanley). */
class WorkdayAdapterTest {

  private static final String HOST = "https://acme.wd5.myworkdayjobs.com";
  private static final String API = HOST + "/wday/cxs/acme/AcmeCareers";
  private final JsonMapper json = JsonMapper.builder().build();

  /** Fake Workday: answers POSTs by offset and GETs by URL, and records the request bodies. */
  static final class FakeWorkday implements BoardFetcher {
    final Map<String, String> details;
    final String firstPage;
    final String secondPage;
    final List<String> posts = new ArrayList<>();
    final List<String> gets = new ArrayList<>();

    FakeWorkday(String firstPage, String secondPage, Map<String, String> details) {
      this.firstPage = firstPage;
      this.secondPage = secondPage;
      this.details = details;
    }

    @Override
    public byte[] get(String url) {
      gets.add(url);
      String body = details.get(url);
      if (body == null) throw new SourceException(SourceException.Kind.NOT_FOUND, "The board was not found (HTTP 404)");
      return body.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public byte[] post(String url, String body) {
      posts.add(url + " " + body);
      if (!url.equals(API + "/jobs")) throw new SourceException(SourceException.Kind.NOT_FOUND, "The board was not found (HTTP 422)");
      return (body.contains("\"offset\":0") ? firstPage : secondPage).getBytes(StandardCharsets.UTF_8);
    }
  }

  private static final String FACETS_WITH_TOP_LEVEL_COUNTRY =
      """
      "facets":[{"facetParameter":"jobFamilyGroup","descriptor":"Job Category","values":[{"descriptor":"Software","id":"aa11","count":5}]},
                {"facetParameter":"Location_Country","descriptor":"Country","values":[{"descriptor":"United States","id":"us1","count":9},{"descriptor":"India","id":"c4f78be1a8f14da0ab49ce1162348a5e","count":2}]}]
      """;

  private static final String FACETS_NESTED_COUNTRY =
      """
      "facets":[{"facetParameter":"locationMainGroup","descriptor":"Location","values":[
         {"facetParameter":"locationHierarchy2","descriptor":"Location Type","values":[]},
         {"facetParameter":"locationHierarchy1","descriptor":"Locations","values":[{"descriptor":"India","id":"2fcb99c455831013ea52b82135ba3266","count":243}]}]}]
      """;

  private static String page(int total, String facets, String... postings) {
    return "{\"total\":" + total + "," + (facets.isEmpty() ? "" : facets + ",") + "\"jobPostings\":[" + String.join(",", postings) + "],\"userAuthenticated\":false}";
  }

  private static String posting(String title, String path, String locations, String reqId) {
    return "{\"title\":\"" + title + "\",\"externalPath\":\"" + path + "\",\"locationsText\":\"" + locations + "\",\"postedOn\":\"Posted Today\",\"bulletFields\":[\"" + reqId + "\"]}";
  }

  private WorkdayAdapter adapter(BoardFetcher fetcher) {
    return new WorkdayAdapter(fetcher, json, WorkdayAdapter.DEFAULT_HOST_TEMPLATE, "India", 1000, Duration.ZERO);
  }

  @Test
  void boardNamesNeedTenantPodAndSiteAndNothingElse() {
    var a = adapter(new FakeWorkday("{}", "{}", Map.of()));
    assertThat(a.isValidBoardToken("nvidia:wd5:NVIDIAExternalCareerSite")).isTrue();
    assertThat(a.isValidBoardToken("ms:wd5:External")).isTrue();
    for (String bad : new String[] {"", "nvidia", "nvidia:wd5", "nvidia:wd5:Site:extra", "NVIDIA:wd5:Site", "nvidia:pod5:Site", "nvidia.evil.com:wd5:Site", "nvidia:wd5:../x", "nvidia:wd5:a/b", "nvidia:wd5:", null}) {
      assertThat(a.isValidBoardToken(bad)).as(String.valueOf(bad)).isFalse();
    }
  }

  @Test
  void listsPostingsAcrossPagesWithTheCountryFilterAndBuildsOpenableAddresses() {
    String first = page(21, FACETS_WITH_TOP_LEVEL_COUNTRY, posting("Java Developer", "/job/Mumbai/Java-Developer_JR1", "Mumbai, India", "JR1"));
    String second = page(0, "", posting("Backend Engineer", "/job/Pune/Backend-Engineer_JR2", "Pune, India", "JR2"), posting("Java Developer", "/job/Mumbai/Java-Developer_JR1", "Mumbai, India", "JR1"));
    var fake = new FakeWorkday(first, second, Map.of());
    var jobs = adapter(fake).list("acme:wd5:AcmeCareers");

    assertThat(jobs).extracting(RawJob::externalId).containsExactly("JR1", "JR2"); // the same posting on two pages counts once
    assertThat(jobs.get(0).url()).isEqualTo(HOST + "/en-US/AcmeCareers/job/Mumbai/Java-Developer_JR1");
    assertThat(jobs.get(0).location()).isEqualTo("Mumbai, India");
    assertThat(jobs.get(0).descriptionText()).isNull();
    // 1st call: no filter, to learn the filters; then the country filter from the first page onwards
    assertThat(fake.posts.get(0)).contains("\"appliedFacets\":{}").contains("\"offset\":0");
    assertThat(fake.posts.get(1)).contains("\"appliedFacets\":{\"Location_Country\":[\"c4f78be1a8f14da0ab49ce1162348a5e\"]}").contains("\"offset\":0").contains("\"limit\":20");
    assertThat(fake.posts.get(2)).contains("\"offset\":20");
    assertThat(fake.posts).hasSize(3);
  }

  @Test
  void findsTheCountryFilterEvenWhenTheSiteNestsItUnderALocationGroup() {
    var fake = new FakeWorkday(page(1, FACETS_NESTED_COUNTRY, posting("SWE", "/job/India-Pune/SWE_JR9", "India, Pune", "JR9")), "{}", Map.of());
    adapter(fake).list("acme:wd5:AcmeCareers");
    assertThat(fake.posts.get(1)).contains("\"appliedFacets\":{\"locationHierarchy1\":[\"2fcb99c455831013ea52b82135ba3266\"]}");
  }

  @Test
  void aSiteWithoutACountryFilterIsReadInFullAndLeftToTheLocationRules() {
    var fake = new FakeWorkday(page(1, "\"facets\":[{\"facetParameter\":\"locations\",\"descriptor\":\"Locations\",\"values\":[]}]", posting("Engineer", "/job/IND-Pune/Engineer_R5", "IND-Pune EON", "R5")), "{}", Map.of());
    var jobs = adapter(fake).list("acme:wd5:AcmeCareers");
    assertThat(jobs).hasSize(1);
    assertThat(fake.posts).hasSize(1); // the unfiltered first page is reused
  }

  @Test
  void anEmptySiteIsAnEmptyListAndAWrongShapeIsABadResponse() {
    assertThat(adapter(new FakeWorkday(page(0, "", new String[0]), "{}", Map.of())).list("acme:wd5:AcmeCareers")).isEmpty();
    assertThatThrownBy(() -> adapter(new FakeWorkday("{\"total\":3}", "{}", Map.of())).list("acme:wd5:AcmeCareers"))
        .isInstanceOfSatisfying(SourceException.class, e -> assertThat(e.kind()).isEqualTo(SourceException.Kind.BAD_RESPONSE));
    assertThatThrownBy(() -> adapter(new FakeWorkday("<html>", "{}", Map.of())).list("acme:wd5:AcmeCareers"))
        .isInstanceOfSatisfying(SourceException.class, e -> assertThat(e.kind()).isEqualTo(SourceException.Kind.BAD_RESPONSE));
    assertThatThrownBy(() -> adapter(new FakeWorkday("{}", "{}", Map.of())).list("acme:wd5:WrongSite"))
        .isInstanceOfSatisfying(SourceException.class, e -> assertThat(e.kind()).isEqualTo(SourceException.Kind.NOT_FOUND));
  }

  @Test
  void postingsWithoutTitleOrPathAreSkippedAndTheRequisitionNumberIsTheId() {
    String first = page(3, "", "{\"title\":\"\",\"externalPath\":\"/job/x\"}", "{\"title\":\"No path\"}", posting("Engineer", "/job/Pune/Engineer_JR7", "Pune", "JR7"));
    var jobs = adapter(new FakeWorkday(first, "{}", Map.of())).list("acme:wd5:AcmeCareers");
    assertThat(jobs).hasSize(1);
    assertThat(jobs.get(0).externalId()).isEqualTo("JR7");
  }

  @Test
  void aPostingWithSeveralPlacesIsRecognisedAndGetsItsRealPlacesFromTheDetails() {
    var list = posting("Java Developer", "/job/Many/Java-Developer_JR3", "3 Locations", "JR3");
    String detail =
        """
        {"jobPostingInfo":{"title":"Java Developer","location":"India, Bengaluru","additionalLocations":["India, Hyderabad","India, Pune"],
          "startDate":"2026-11-12","timeType":"Full time","jobReqId":"JR3","remoteType":"Hybrid",
          "jobDescription":"<p>Build <b>Java</b> services &amp; APIs.</p><ul><li>Spring Boot</li><li>MySQL</li></ul><script>alert(1)</script>"}}
        """;
    var fake = new FakeWorkday(page(1, "", list), "{}", Map.of(API + "/job/Many/Java-Developer_JR3", detail));
    var a = adapter(fake);
    RawJob raw = a.list("acme:wd5:AcmeCareers").get(0);

    assertThat(a.locationNeedsDetail(raw)).isTrue();
    RawJob enriched = a.enrich("acme:wd5:AcmeCareers", raw);
    assertThat(enriched.location()).isEqualTo("India, Bengaluru; India, Hyderabad; India, Pune");
    assertThat(enriched.workMode()).isEqualTo(WorkMode.HYBRID);
    assertThat(enriched.employmentType()).isEqualTo("Full time");
    assertThat(enriched.postedAt()).isEqualTo(Instant.parse("2026-11-12T00:00:00Z"));
    assertThat(enriched.descriptionText()).contains("Build Java services & APIs.").contains("• Spring Boot").contains("• MySQL").doesNotContain("<").doesNotContain("alert");
    assertThat(fake.gets).containsExactly(API + "/job/Many/Java-Developer_JR3");
    assertThat(a.locationNeedsDetail(enriched)).isFalse();
  }

  @Test
  void aSinglePlaceIsNotMarkedAsIncomplete() {
    var a = adapter(new FakeWorkday("{}", "{}", Map.of()));
    var job = new RawJob("1", "t", "India, Pune", null, null, WorkMode.UNKNOWN, HOST + "/en-US/AcmeCareers/job/x", null, null, null);
    assertThat(a.locationNeedsDetail(job)).isFalse();
    assertThat(a.locationNeedsDetail(new RawJob("1", "t", "2 Locations", null, null, WorkMode.UNKNOWN, "u", null, null, null))).isTrue();
    assertThat(a.locationNeedsDetail(new RawJob("1", "t", null, null, null, WorkMode.UNKNOWN, "u", null, null, null))).isFalse();
  }

  @Test
  void aWithdrawnPostingIsReportedAsNotFoundAndAForeignAddressIsRefused() {
    var a = adapter(new FakeWorkday("{}", "{}", Map.of()));
    var gone = new RawJob("1", "t", "x", null, null, WorkMode.UNKNOWN, HOST + "/en-US/AcmeCareers/job/gone_JR1", null, null, null);
    assertThatThrownBy(() -> a.enrich("acme:wd5:AcmeCareers", gone)).isInstanceOfSatisfying(SourceException.class, e -> assertThat(e.kind()).isEqualTo(SourceException.Kind.NOT_FOUND));
    var foreign = new RawJob("1", "t", "x", null, null, WorkMode.UNKNOWN, "https://evil.example/en-US/AcmeCareers/job/x", null, null, null);
    assertThatThrownBy(() -> a.enrich("acme:wd5:AcmeCareers", foreign)).isInstanceOfSatisfying(SourceException.class, e -> assertThat(e.kind()).isEqualTo(SourceException.Kind.BAD_RESPONSE));
  }

  @Test
  void theNumberOfPostingsReadIsCapped() {
    StringBuilder many = new StringBuilder();
    for (int i = 0; i < 20; i++) many.append(i > 0 ? "," : "").append(posting("Engineer " + i, "/job/p/e" + i + "_J" + i, "Pune", "J" + i));
    var fake = new FakeWorkday("{\"total\":500,\"jobPostings\":[" + many + "]}", "{\"total\":0,\"jobPostings\":[" + many.toString().replace("_J", "_K").replace("\"J", "\"K") + "]}", Map.of());
    var capped = new WorkdayAdapter(fake, json, WorkdayAdapter.DEFAULT_HOST_TEMPLATE, "", 30, Duration.ZERO);
    assertThat(capped.list("acme:wd5:AcmeCareers").size()).isBetween(30, 40);
    assertThat(fake.posts).hasSize(2);
  }
}
