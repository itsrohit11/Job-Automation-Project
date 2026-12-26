package com.jobautomation.scheduler.application;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.jobautomation.common.security.ServiceTokenIssuer;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Asks user-profile-service who the (single) user is, so the schedule has an owner without anyone signing in. */
@Component
public class UserDirectory {

  private static final Logger log = LoggerFactory.getLogger(UserDirectory.class);

  @JsonIgnoreProperties(ignoreUnknown = true)
  record Primary(String id, String username) {}

  private final RestClient client;
  private final ServiceTokenIssuer tokens;

  public UserDirectory(ServiceTokenIssuer tokens, @Value("${app.user-profile.base-url:http://localhost:8081}") String baseUrl) {
    HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
    factory.setReadTimeout(Duration.ofSeconds(10));
    this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    this.tokens = tokens;
  }

  /** @return the user id, or empty when the profile service is not reachable or has no user yet */
  public Optional<String> primaryUserId() {
    try {
      Primary p = client.get().uri("/api/v1/internal/users/primary").header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.token()).retrieve().body(Primary.class);
      return p == null || p.id() == null ? Optional.empty() : Optional.of(p.id());
    } catch (RestClientException e) {
      log.atWarn().addKeyValue("error", e.getClass().getSimpleName()).log("The profile service could not be asked for the user (will retry)");
      return Optional.empty();
    }
  }
}
