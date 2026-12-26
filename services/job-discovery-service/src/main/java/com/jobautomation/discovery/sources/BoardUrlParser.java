package com.jobautomation.discovery.sources;

import java.net.URI;
import java.util.Optional;

/**
 * Recognises a company's job-board address so the user can paste the link of the careers page instead of
 * knowing the board name: {@code boards.greenhouse.io/stripe}, {@code job-boards.greenhouse.io/stripe/jobs/123},
 * {@code jobs.lever.co/spotify}, {@code jobs.eu.lever.co/acme}.
 */
public final class BoardUrlParser {

  public record Board(SourceType type, String token) {}

  private static final java.util.regex.Pattern WORKDAY_HOST = java.util.regex.Pattern.compile("^([a-z0-9-]+)\\.(wd[0-9]+)\\.myworkdayjobs\\.com$");
  private static final java.util.regex.Pattern LOCALE = java.util.regex.Pattern.compile("^[a-z]{2}([-_][A-Za-z]{2})?$");

  private BoardUrlParser() {}

  /** {@code https://nvidia.wd5.myworkdayjobs.com/en-US/NVIDIAExternalCareerSite/job/...}: skips the language part. */
  private static Optional<Board> workdayBoard(String tenant, String pod, String[] pathParts) {
    int i = 1;
    if (pathParts.length > i && LOCALE.matcher(pathParts[i]).matches()) i++;
    String site = pathParts.length > i ? pathParts[i] : "";
    if (site.isBlank()) return Optional.empty();
    String token = tenant + ":" + pod + ":" + site;
    return WorkdayAdapter.parseToken(token).isPresent() ? Optional.of(new Board(SourceType.WORKDAY, token)) : Optional.empty();
  }

  public static Optional<Board> parse(String input) {
    if (input == null || input.isBlank()) return Optional.empty();
    String text = input.strip();
    if (!text.contains("://")) text = "https://" + text;
    URI uri;
    try {
      uri = URI.create(text);
    } catch (IllegalArgumentException e) {
      return Optional.empty();
    }
    String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(java.util.Locale.ROOT);
    String path = uri.getPath() == null ? "" : uri.getPath();
    String[] parts = path.split("/");
    String first = parts.length > 1 ? parts[1] : "";

    java.util.regex.Matcher workday = WORKDAY_HOST.matcher(host);
    if (workday.matches()) return workdayBoard(workday.group(1), workday.group(2), parts);

    SourceType type =
        switch (host) {
          case "boards.greenhouse.io", "job-boards.greenhouse.io", "job-boards.eu.greenhouse.io" -> SourceType.GREENHOUSE;
          case "jobs.lever.co" -> SourceType.LEVER;
          case "jobs.eu.lever.co" -> SourceType.LEVER_EU;
          default -> null;
        };
    if (type == null) return Optional.empty();
    if (type == SourceType.GREENHOUSE && first.equals("embed")) {
      // boards.greenhouse.io/embed/job_board?for=<token>
      String query = uri.getQuery() == null ? "" : uri.getQuery();
      for (String pair : query.split("&")) {
        if (pair.startsWith("for=")) first = pair.substring(4);
      }
    }
    return first.isBlank() ? Optional.empty() : Optional.of(new Board(type, first));
  }
}
