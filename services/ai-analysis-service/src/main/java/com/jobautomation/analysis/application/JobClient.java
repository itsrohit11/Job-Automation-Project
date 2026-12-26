package com.jobautomation.analysis.application;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.jobautomation.analysis.config.AiProperties;
import com.jobautomation.common.security.ServiceTokenIssuer;
import java.time.Instant;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Reads one job (with its description) from job-discovery-service (internal endpoint, service token). */
@Component
public class JobClient {

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record Job(String id, String userId, String companyName, String title, String location, String workMode, String department, String employmentType, String description, String applyUrl, Instant postedAt, String status) {}

  private final RestClient client;
  private final ServiceTokenIssuer tokens;

  public JobClient(ServiceTokenIssuer tokens, AiProperties props) {
    this.client = ServiceHttp.client(props.getJobDiscoveryBaseUrl());
    this.tokens = tokens;
  }

  public Job fetch(String jobId) {
    try {
      Job job = client.get().uri("/api/v1/internal/jobs/{id}", jobId).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.token()).retrieve().body(Job.class);
      if (job == null) throw new UpstreamException("The job service returned nothing for this job", false, null);
      return job;
    } catch (HttpClientErrorException.NotFound e) {
      throw new UpstreamException("The job no longer exists", true, e);
    } catch (RestClientException e) {
      throw new UpstreamException("The job could not be read from the job service (" + e.getClass().getSimpleName() + ")", false, e);
    }
  }
}
