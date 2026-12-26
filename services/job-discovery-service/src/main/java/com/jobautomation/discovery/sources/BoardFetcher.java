package com.jobautomation.discovery.sources;

/** Reads one URL of a public job-board API. The only place that touches the network (replaced by a fake in tests). */
public interface BoardFetcher {

  /** @return the response body of a successful (200) answer; throws {@link SourceException} otherwise */
  byte[] get(String url);

  /**
   * POST of a JSON body (Workday's public job search is a POST that only reads). Not every fetcher needs it.
   *
   * @return the response body of a successful (200) answer; throws {@link SourceException} otherwise
   */
  default byte[] post(String url, String jsonBody) {
    throw new UnsupportedOperationException("POST is not supported by this fetcher");
  }
}
