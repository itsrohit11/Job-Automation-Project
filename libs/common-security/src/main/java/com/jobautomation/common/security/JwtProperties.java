package com.jobautomation.common.security;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code app.security.jwt.*} and {@code app.security.public-paths}. The secret is never given a default:
 * a service without {@code JWT_SECRET} refuses to start.
 */
@ConfigurationProperties(prefix = "app.security")
public class JwtProperties {

  private Jwt jwt = new Jwt();

  /** Paths reachable without a token (in addition to the health endpoints). */
  private List<String> publicPaths = List.of();

  public Jwt getJwt() {
    return jwt;
  }

  public void setJwt(Jwt jwt) {
    this.jwt = jwt;
  }

  public List<String> getPublicPaths() {
    return publicPaths;
  }

  public void setPublicPaths(List<String> publicPaths) {
    this.publicPaths = publicPaths;
  }

  public static class Jwt {
    private String secret;
    private String issuer = "job-automation";
    private Duration accessTtl = Duration.ofMinutes(30);

    public String getSecret() {
      return secret;
    }

    public void setSecret(String secret) {
      this.secret = secret;
    }

    public String getIssuer() {
      return issuer;
    }

    public void setIssuer(String issuer) {
      this.issuer = issuer;
    }

    public Duration getAccessTtl() {
      return accessTtl;
    }

    public void setAccessTtl(Duration accessTtl) {
      this.accessTtl = accessTtl;
    }
  }
}
