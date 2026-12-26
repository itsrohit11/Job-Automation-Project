package com.jobautomation.discovery.sources;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Greenhouse Job Board API (public, no authentication for GET):
 * {@code GET https://boards-api.greenhouse.io/v1/boards/{board}/jobs} lists jobs without descriptions (small),
 * {@code .../jobs/{id}} returns one job with its description. Description HTML is escaped once more by Greenhouse.
 */
@Component
public class GreenhouseAdapter implements JobSourceAdapter {

  public static final String DEFAULT_BASE = "https://boards-api.greenhouse.io/v1/boards/";

  private final BoardFetcher fetcher;
  private final JsonMapper json;
  private final String base;

  /** {@code base} is configurable only so that tests can point it at a local fake board; the default is the real API. */
  public GreenhouseAdapter(BoardFetcher fetcher, JsonMapper json, @Value("${app.sources.greenhouse-base:" + DEFAULT_BASE + "}") String base) {
    this.fetcher = fetcher;
    this.json = json;
    this.base = base.endsWith("/") ? base : base + "/";
  }

  @Override
  public SourceType type() {
    return SourceType.GREENHOUSE;
  }

  @Override
  public boolean listIncludesDescription() {
    return false;
  }

  @Override
  public List<RawJob> list(String boardToken) {
    JsonNode root = parse(fetcher.get(base + boardToken + "/jobs"));
    JsonNode jobs = root.path("jobs");
    if (!jobs.isArray()) {
      throw new SourceException(SourceException.Kind.BAD_RESPONSE, "Greenhouse answered without a job list");
    }
    List<RawJob> result = new ArrayList<>(jobs.size());
    for (JsonNode j : jobs) {
      String id = j.path("id").asString("");
      String title = j.path("title").asString("").strip();
      String url = j.path("absolute_url").asString("");
      if (id.isEmpty() || title.isEmpty() || url.isEmpty()) continue; // a posting we cannot identify or open is useless
      String location = j.path("location").path("name").asString(null);
      result.add(new RawJob(id, title, location, null, null, WorkMode.fromText(location), url, instant(j.path("updated_at").asString(null)), null, null));
    }
    return result;
  }

  @Override
  public RawJob enrich(String boardToken, RawJob job) {
    JsonNode d = parse(fetcher.get(base + boardToken + "/jobs/" + job.externalId()));
    String department = null;
    JsonNode departments = d.path("departments");
    if (departments.isArray() && !departments.isEmpty()) {
      department = departments.get(0).path("name").asString(null);
    }
    return job.withDetails(department, instant(d.path("first_published").asString(null)), HtmlText.fromEscapedHtml(d.path("content").asString(null)));
  }

  private JsonNode parse(byte[] body) {
    try {
      return json.readTree(body);
    } catch (RuntimeException e) {
      throw new SourceException(SourceException.Kind.BAD_RESPONSE, "Greenhouse answered with something that is not JSON", e);
    }
  }

  static Instant instant(String iso) {
    if (iso == null || iso.isBlank()) return null;
    try {
      return OffsetDateTime.parse(iso).toInstant();
    } catch (DateTimeParseException e) {
      return null;
    }
  }
}
