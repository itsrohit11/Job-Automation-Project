package com.jobautomation.discovery.sources;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Workday career sites. Each Workday customer ("tenant") has a public job search that its own career page uses:
 * {@code POST https://{tenant}.{pod}.myworkdayjobs.com/wday/cxs/{tenant}/{site}/jobs} lists postings (20 per page) and
 * {@code GET .../wday/cxs/{tenant}/{site}{externalPath}} returns one posting with its description. It is not a
 * documented API, so it can change without notice; it needs no login and only reads.
 *
 * <p>The board name is {@code tenant:pod:site}, for example {@code nvidia:wd5:NVIDIAExternalCareerSite}, taken from the
 * career-page address {@code https://nvidia.wd5.myworkdayjobs.com/NVIDIAExternalCareerSite}. The host is always built
 * from three validated parts and ends in {@code .myworkdayjobs.com}, so a watchlist entry cannot point elsewhere.
 *
 * <p>Many Workday sites list jobs worldwide, so when the site has a country filter with the configured country
 * (default India) the list is requested with that filter. Postings with several places show only "3 Locations" in the
 * list; {@link #locationNeedsDetail} lets the scanner judge them by the real places after {@link #enrich}.
 */
public class WorkdayAdapter implements JobSourceAdapter {

  public static final String DEFAULT_HOST_TEMPLATE = "https://%s.%s.myworkdayjobs.com";
  static final int PAGE_SIZE = 20;

  private static final Pattern TENANT = Pattern.compile("^[a-z0-9][a-z0-9-]{0,39}$");
  private static final Pattern POD = Pattern.compile("^wd[0-9]{1,3}$");
  private static final Pattern SITE = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9_-]{0,59}$");
  private static final Pattern MANY_LOCATIONS = Pattern.compile("^\\d+\\s+locations?$", Pattern.CASE_INSENSITIVE);

  /** The three parts of a board name. */
  public record Site(String tenant, String pod, String site) {
    public String token() {
      return tenant + ":" + pod + ":" + site;
    }
  }

  private final BoardFetcher fetcher;
  private final JsonMapper json;
  private final String hostTemplate;
  private final String country;
  private final int maxJobs;
  private final Duration pageDelay;

  /**
   * @param hostTemplate how the host is built from tenant and pod (configurable only so that tests can use a local
   *     fake); {@code country} the country the list is limited to when the site offers such a filter (blank: none)
   */
  public WorkdayAdapter(BoardFetcher fetcher, JsonMapper json, String hostTemplate, String country, int maxJobs, Duration pageDelay) {
    this.fetcher = fetcher;
    this.json = json;
    this.hostTemplate = hostTemplate;
    this.country = country == null ? "" : country.strip();
    this.maxJobs = maxJobs;
    this.pageDelay = pageDelay;
  }

  @Override
  public SourceType type() {
    return SourceType.WORKDAY;
  }

  @Override
  public boolean isValidBoardToken(String token) {
    return parseToken(token).isPresent();
  }

  /** @return the parts of {@code tenant:pod:site}, or empty when the name is not valid */
  public static Optional<Site> parseToken(String token) {
    if (token == null) return Optional.empty();
    String[] p = token.strip().split(":", -1);
    if (p.length != 3) return Optional.empty();
    if (!TENANT.matcher(p[0]).matches() || !POD.matcher(p[1]).matches() || !SITE.matcher(p[2]).matches()) return Optional.empty();
    return Optional.of(new Site(p[0], p[1], p[2]));
  }

  @Override
  public boolean listIncludesDescription() {
    return false;
  }

  @Override
  public boolean locationNeedsDetail(RawJob job) {
    return job.location() != null && MANY_LOCATIONS.matcher(job.location().strip()).matches();
  }

  @Override
  public List<RawJob> list(String boardToken) {
    Site site = site(boardToken);
    String host = host(site);
    String api = apiBase(site, host);

    // The first page without a filter tells which filters this site offers.
    JsonNode first = search(api, "{}", 0);
    String facetBody = countryFilter(first).orElse("{}");

    List<RawJob> result = new ArrayList<>();
    Set<String> seen = new HashSet<>();
    int offset = 0;
    int total = Integer.MAX_VALUE;
    while (offset < total && result.size() < maxJobs) {
      JsonNode page = offset == 0 && facetBody.equals("{}") ? first : search(api, facetBody, offset);
      if (offset == 0) total = Math.max(0, page.path("total").asInt(0)); // later pages may report 0
      JsonNode postings = page.path("jobPostings");
      if (!postings.isArray()) {
        throw new SourceException(SourceException.Kind.BAD_RESPONSE, "Workday answered without a list of postings");
      }
      if (postings.isEmpty()) break;
      for (JsonNode p : postings) {
        RawJob job = toJob(p, host, site);
        if (job != null && seen.add(job.externalId())) result.add(job);
      }
      offset += PAGE_SIZE;
      if (offset < total && result.size() < maxJobs) pause();
    }
    return result;
  }

  @Override
  public RawJob enrich(String boardToken, RawJob job) {
    Site site = site(boardToken);
    String host = host(site);
    String prefix = host + "/en-US/" + site.site();
    if (!job.url().startsWith(prefix)) {
      throw new SourceException(SourceException.Kind.BAD_RESPONSE, "A Workday posting has an unexpected address");
    }
    String externalPath = job.url().substring(prefix.length());
    JsonNode info = parse(fetcher.get(apiBase(site, host) + externalPath)).path("jobPostingInfo");
    if (info.isMissingNode() || !info.isObject()) {
      throw new SourceException(SourceException.Kind.BAD_RESPONSE, "Workday answered a posting without its details");
    }
    String location = places(info);
    String remoteType = info.path("remoteType").asString("");
    WorkMode mode = WorkMode.fromText(remoteType + " " + (location == null ? "" : location));
    String timeType = info.path("timeType").asString(null);
    Instant posted = null;
    String start = info.path("startDate").asString(null);
    if (start != null && !start.isBlank()) {
      try {
        posted = LocalDate.parse(start.strip()).atStartOfDay().toInstant(ZoneOffset.UTC);
      } catch (DateTimeParseException ignored) {
        // keep no date: a missing date is never a reason to drop a job
      }
    }
    String text = HtmlText.toPlainText(info.path("jobDescription").asString(null));
    return job.withLocation(location != null ? location : job.location(), mode != WorkMode.UNKNOWN ? mode : job.workMode(), timeType).withDetails(null, posted, text.isBlank() ? null : text);
  }

  // ---- helpers ----------------------------------------------------------------------------------------------

  private static Site site(String token) {
    return parseToken(token).orElseThrow(() -> new SourceException(SourceException.Kind.NOT_FOUND, "The Workday board name must look like tenant:pod:site"));
  }

  private String host(Site site) {
    return String.format(hostTemplate, site.tenant(), site.pod());
  }

  private static String apiBase(Site site, String host) {
    return host + "/wday/cxs/" + site.tenant() + "/" + site.site();
  }

  private JsonNode search(String api, String appliedFacetsJson, int offset) {
    String body = "{\"appliedFacets\":" + appliedFacetsJson + ",\"limit\":" + PAGE_SIZE + ",\"offset\":" + offset + ",\"searchText\":\"\"}";
    return parse(fetcher.post(api + "/jobs", body));
  }

  private JsonNode parse(byte[] body) {
    try {
      return json.readTree(body);
    } catch (RuntimeException e) {
      throw new SourceException(SourceException.Kind.BAD_RESPONSE, "Workday answered with something that is not JSON", e);
    }
  }

  /** {@code {"locationHierarchy1":["<id>"]}} for the configured country, when the site has such a filter. */
  private Optional<String> countryFilter(JsonNode firstPage) {
    if (country.isEmpty()) return Optional.empty();
    JsonNode facets = firstPage.path("facets");
    if (!facets.isArray()) return Optional.empty();
    for (JsonNode facet : facets) {
      Optional<String> found = findCountry(facet, facet.path("facetParameter").asString(""));
      if (found.isPresent()) return found;
    }
    return Optional.empty();
  }

  private Optional<String> findCountry(JsonNode node, String parameter) {
    JsonNode values = node.path("values");
    if (!values.isArray()) return Optional.empty();
    for (JsonNode v : values) {
      String id = v.path("id").asString("");
      if (!id.isEmpty() && !parameter.isEmpty() && country.equalsIgnoreCase(v.path("descriptor").asString("").strip()) && id.matches("^[A-Za-z0-9]+$")) {
        return Optional.of("{\"" + parameter + "\":[\"" + id + "\"]}");
      }
      if (v.path("values").isArray()) {
        String nested = v.path("facetParameter").asString(parameter);
        Optional<String> found = findCountry(v, nested.isEmpty() ? parameter : nested);
        if (found.isPresent()) return found;
      }
    }
    return Optional.empty();
  }

  private RawJob toJob(JsonNode p, String host, Site site) {
    String path = p.path("externalPath").asString("");
    String title = p.path("title").asString("").strip();
    if (path.isEmpty() || !path.startsWith("/") || title.isEmpty()) return null; // not identifiable or openable
    String id = null;
    JsonNode bullets = p.path("bulletFields");
    if (bullets.isArray() && !bullets.isEmpty()) id = bullets.get(0).asString("").strip();
    if (id == null || id.isEmpty() || id.length() > 100) id = path.substring(path.lastIndexOf('/') + 1);
    if (id.isEmpty() || id.length() > 100) return null;
    String location = p.path("locationsText").asString(null);
    String url = host + "/en-US/" + site.site() + path;
    return new RawJob(id, title, location, null, p.path("timeType").asString(null), WorkMode.fromText(location), url, null, null, null);
  }

  /** The main place and the additional places of one posting, e.g. "India, Bengaluru; India, Hyderabad". */
  private static String places(JsonNode info) {
    List<String> parts = new ArrayList<>();
    String main = info.path("location").asString("").strip();
    if (!main.isEmpty()) parts.add(main);
    JsonNode more = info.path("additionalLocations");
    if (more.isArray()) {
      for (JsonNode m : more) {
        String s = m.asString("").strip();
        if (!s.isEmpty() && !parts.contains(s)) parts.add(s);
      }
    }
    return parts.isEmpty() ? null : String.join("; ", parts);
  }

  private void pause() {
    if (pageDelay.isZero() || pageDelay.isNegative()) return;
    try {
      Thread.sleep(pageDelay.toMillis());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
