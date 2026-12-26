package com.jobautomation.analysis.application;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.jobautomation.analysis.config.AiProperties;
import com.jobautomation.common.security.ServiceTokenIssuer;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Reads the minimal candidate data from user-profile-service. The endpoint returns no name, e-mail, phone, address
 * or links, so nothing that identifies the person can reach the model.
 */
@Component
public class ProfileClient {

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record AnalysisSkill(String name, String category, String proficiency, Double years) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record AnalysisRole(String title, String company, String start, String end, boolean current, String technologies, List<String> highlights) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record AnalysisProfile(String headline, String summary, String country, Double totalYears, List<AnalysisSkill> skills, List<AnalysisRole> roles) {
    public boolean isEmpty() {
      return (skills == null || skills.isEmpty()) && (roles == null || roles.isEmpty());
    }
  }

  private final RestClient client;
  private final ServiceTokenIssuer tokens;

  public ProfileClient(ServiceTokenIssuer tokens, AiProperties props) {
    this.client = ServiceHttp.client(props.getUserProfileBaseUrl());
    this.tokens = tokens;
  }

  public AnalysisProfile fetch(String userId) {
    try {
      AnalysisProfile p = client.get().uri("/api/v1/internal/users/{id}/profile-for-analysis", userId).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.token()).retrieve().body(AnalysisProfile.class);
      if (p == null) throw new UpstreamException("The profile service returned no profile", false, null);
      return p;
    } catch (HttpClientErrorException.NotFound e) {
      throw new UpstreamException("The user no longer exists", true, e);
    } catch (RestClientException e) {
      throw new UpstreamException("Your profile could not be read from the profile service (" + e.getClass().getSimpleName() + ")", false, e);
    }
  }
}
