package com.jobautomation.discovery.sources;

import java.util.List;

/**
 * One job-board product. Adapters only read public, documented endpoints and never log in. To add a source,
 * implement this interface and register it as a Spring bean.
 */
public interface JobSourceAdapter {

  SourceType type();

  /** Valid board names look like this; anything else is rejected before a URL is built. */
  default boolean isValidBoardToken(String token) {
    return token != null && token.matches("^[A-Za-z0-9][A-Za-z0-9._-]{0,99}$");
  }

  /** All open jobs of a board (cheap: no descriptions where the API can leave them out). */
  List<RawJob> list(String boardToken);

  /** True when {@link #list} already contains descriptions, so {@link #enrich} is not needed. */
  boolean listIncludesDescription();

  /**
   * True when the location in the list is incomplete (Workday: "3 Locations"), so a location wish must not reject
   * the job before its details are read; the scanner checks the location again after {@link #enrich}.
   */
  default boolean locationNeedsDetail(RawJob job) {
    return false;
  }

  /** Fetches the details (description, first publication date) of one job. */
  RawJob enrich(String boardToken, RawJob job);
}
