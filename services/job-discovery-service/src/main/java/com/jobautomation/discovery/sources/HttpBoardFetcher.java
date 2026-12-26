package com.jobautomation.discovery.sources;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Plain GET with timeouts and a size cap. The hosts are fixed by the adapters (never taken from user input), so
 * a watchlist entry cannot make the service call an arbitrary address. No cookies, no credentials are sent.
 */
@Component
public class HttpBoardFetcher implements BoardFetcher {

  private static final Logger log = LoggerFactory.getLogger(HttpBoardFetcher.class);

  private final RestClient client;
  private final long maxBytes;

  public HttpBoardFetcher(
      @Value("${app.sources.connect-timeout:5s}") Duration connectTimeout,
      @Value("${app.sources.read-timeout:30s}") Duration readTimeout,
      @Value("${app.sources.max-response-bytes:26214400}") long maxBytes) {
    HttpClient httpClient = HttpClient.newBuilder().connectTimeout(connectTimeout).followRedirects(HttpClient.Redirect.NORMAL).build();
    JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
    factory.setReadTimeout(readTimeout);
    this.client =
        RestClient.builder()
            .requestFactory(factory)
            .defaultHeader(HttpHeaders.USER_AGENT, "JobAutomation/0.3 (personal job search tool; reads public job boards)")
            .defaultHeader(HttpHeaders.ACCEPT, "application/json")
            .build();
    this.maxBytes = maxBytes;
  }

  @Override
  public byte[] get(String url) {
    return call(() -> client.get().uri(java.net.URI.create(url)), false);
  }

  /** Workday answers an unknown site with HTTP 422 (and an unknown company with 404): both mean "no such board". */
  @Override
  public byte[] post(String url, String jsonBody) {
    return call(() -> client.post().uri(java.net.URI.create(url)).contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(jsonBody), true);
  }

  private byte[] call(java.util.function.Supplier<RestClient.RequestHeadersSpec<?>> request, boolean notFoundOn422) {
    long started = System.nanoTime();
    try {
      return request
          .get()
          .exchange(
              (req, response) -> {
                int status = response.getStatusCode().value();
                if (status == 404 || (notFoundOn422 && status == 422)) {
                  throw new SourceException(SourceException.Kind.NOT_FOUND, "The board was not found (HTTP " + status + ")");
                }
                if (status != 200) {
                  throw new SourceException(SourceException.Kind.UNAVAILABLE, "The board answered HTTP " + status);
                }
                try (InputStream in = response.getBody()) {
                  return readCapped(in);
                }
              });
    } catch (SourceException e) {
      throw e;
    } catch (RestClientException | IllegalArgumentException e) {
      throw new SourceException(SourceException.Kind.UNAVAILABLE, "The board could not be reached: " + e.getClass().getSimpleName(), e);
    } finally {
      log.atDebug().addKeyValue("durationMs", (System.nanoTime() - started) / 1_000_000).log("Board request finished");
    }
  }

  private byte[] readCapped(InputStream in) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream(64 * 1024);
    byte[] buffer = new byte[16 * 1024];
    long total = 0;
    int n;
    while ((n = in.read(buffer)) != -1) {
      total += n;
      if (total > maxBytes) {
        throw new SourceException(SourceException.Kind.TOO_LARGE, "The board's answer is larger than " + (maxBytes / 1_048_576) + " MB");
      }
      out.write(buffer, 0, n);
    }
    return out.toByteArray();
  }
}
