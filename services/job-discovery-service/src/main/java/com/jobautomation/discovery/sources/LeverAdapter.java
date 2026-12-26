package com.jobautomation.discovery.sources;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Lever Postings API (public, no authentication for GET): {@code GET https://api.lever.co/v0/postings/{site}?mode=json}
 * (EU companies: {@code api.eu.lever.co}). The list already contains the descriptions, so no second call is needed.
 */
public class LeverAdapter implements JobSourceAdapter {

  private final SourceType type;
  private final String base;
  private final BoardFetcher fetcher;
  private final JsonMapper json;

  /** @param base for example {@code https://api.lever.co/v0/postings/} */
  public LeverAdapter(SourceType type, String base, BoardFetcher fetcher, JsonMapper json) {
    this.type = type;
    this.base = base.endsWith("/") ? base : base + "/";
    this.fetcher = fetcher;
    this.json = json;
  }

  @Override
  public SourceType type() {
    return type;
  }

  @Override
  public boolean listIncludesDescription() {
    return true;
  }

  @Override
  public List<RawJob> list(String boardToken) {
    JsonNode root;
    try {
      root = json.readTree(fetcher.get(base + boardToken + "?mode=json"));
    } catch (RuntimeException e) {
      if (e instanceof SourceException) throw e;
      throw new SourceException(SourceException.Kind.BAD_RESPONSE, "Lever answered with something that is not JSON", e);
    }
    if (!root.isArray()) {
      throw new SourceException(SourceException.Kind.BAD_RESPONSE, "Lever answered without a list of postings");
    }
    List<RawJob> result = new ArrayList<>(root.size());
    for (JsonNode p : root) {
      String id = p.path("id").asString("");
      String title = p.path("text").asString("").strip();
      String url = p.path("hostedUrl").asString("");
      if (id.isEmpty() || title.isEmpty() || url.isEmpty()) continue;
      JsonNode categories = p.path("categories");
      String location = location(categories);
      WorkMode mode = switch (p.path("workplaceType").asString("").toLowerCase(java.util.Locale.ROOT)) {
        case "remote" -> WorkMode.REMOTE;
        case "hybrid" -> WorkMode.HYBRID;
        case "on-site", "onsite" -> WorkMode.ONSITE;
        default -> WorkMode.fromText(location);
      };
      Instant created = p.path("createdAt").isNumber() ? Instant.ofEpochMilli(p.path("createdAt").asLong()) : null;
      String department = firstNonBlank(categories.path("department").asString(null), categories.path("team").asString(null));
      result.add(new RawJob(id, title, location, department, categories.path("commitment").asString(null), mode, url, created, created, description(p)));
    }
    return result;
  }

  @Override
  public RawJob enrich(String boardToken, RawJob job) {
    return job; // the list already holds everything
  }

  private static String location(JsonNode categories) {
    JsonNode all = categories.path("allLocations");
    if (all.isArray() && !all.isEmpty()) {
      List<String> parts = new ArrayList<>();
      all.forEach(n -> parts.add(n.asString("")));
      return String.join("; ", parts.stream().filter(s -> !s.isBlank()).toList());
    }
    return categories.path("location").asString(null);
  }

  private static String description(JsonNode p) {
    StringBuilder sb = new StringBuilder();
    append(sb, p.path("descriptionPlain").asString(null));
    JsonNode lists = p.path("lists");
    if (lists.isArray()) {
      for (JsonNode l : lists) {
        append(sb, l.path("text").asString(null));
        append(sb, HtmlText.toPlainText(l.path("content").asString(null)));
      }
    }
    append(sb, p.path("additionalPlain").asString(null));
    String text = sb.toString().strip();
    return text.isEmpty() ? null : text.length() > HtmlText.MAX_CHARS ? text.substring(0, HtmlText.MAX_CHARS) + "\n[text shortened]" : text;
  }

  private static void append(StringBuilder sb, String part) {
    if (part != null && !part.isBlank()) sb.append(part.strip()).append("\n\n");
  }

  private static String firstNonBlank(String a, String b) {
    return a != null && !a.isBlank() ? a : b;
  }
}
