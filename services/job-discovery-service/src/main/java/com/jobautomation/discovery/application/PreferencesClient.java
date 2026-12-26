package com.jobautomation.discovery.application;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.jobautomation.common.security.ServiceTokenIssuer;
import com.jobautomation.discovery.matching.SearchCriteria;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Reads a user's search filters from user-profile-service (internal endpoint, service token). */
@Component
public class PreferencesClient {

  /** What we need from the preferences document; unknown fields are ignored. */
  @JsonIgnoreProperties(ignoreUnknown = true)
  record Remote(
      Integer postedWithinDays,
      List<Role> roles,
      List<String> locations,
      List<String> workModes,
      List<String> requiredSkills,
      List<String> optionalSkills,
      List<String> excludedCompanies,
      List<String> excludedTitles,
      List<String> excludedKeywords) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  record Role(String title, Boolean enabled) {}

  /** The preferences could not be read; the message is safe to show. */
  public static class Unavailable extends RuntimeException {
    public Unavailable(String message, Throwable cause) {
      super(message, cause);
    }
  }

  private final RestClient client;
  private final ServiceTokenIssuer tokens;

  public PreferencesClient(ServiceTokenIssuer tokens, @Value("${app.user-profile.base-url:http://localhost:8081}") String baseUrl) {
    HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
    factory.setReadTimeout(Duration.ofSeconds(10));
    this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    this.tokens = tokens;
  }

  public SearchCriteria fetch(String userId) {
    try {
      Remote r =
          client
              .get()
              .uri("/api/v1/internal/users/{id}/preferences", userId)
              .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.token())
              .retrieve()
              .body(Remote.class);
      if (r == null) throw new Unavailable("The profile service returned no preferences", null);
      List<String> enabledRoles = r.roles() == null ? List.of() : r.roles().stream().filter(x -> x.enabled() == null || x.enabled()).map(Role::title).toList();
      return new SearchCriteria(enabledRoles, r.locations(), r.workModes(), r.requiredSkills(), r.optionalSkills(), r.excludedCompanies(), r.excludedTitles(), r.excludedKeywords(), r.postedWithinDays());
    } catch (RestClientException e) {
      throw new Unavailable("Your job preferences could not be read from the profile service (" + e.getClass().getSimpleName() + ")", e);
    }
  }
}
