package com.jobautomation.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

class ServiceTokenIssuerTest {

  private static final String SECRET = "unit-test-secret-that-is-at-least-32-characters-long";

  /** Clock the test can move forward. */
  static final class MutableClock extends Clock {
    private Instant now = Instant.now();

    void advance(Duration d) {
      now = now.plus(d);
    }

    @Override
    public ZoneOffset getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(java.time.ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }
  }

  private static NimbusJwtDecoder decoder(Clock clock) {
    NimbusJwtDecoder d = NimbusJwtDecoder.withSecretKey(JwtKeys.fromSecret(SECRET)).macAlgorithm(MacAlgorithm.HS256).build();
    d.setJwtValidator(JwtValidators.createDefaultWithIssuer("job-automation"));
    return d;
  }

  @Test
  void tokenCarriesOnlyTheServiceRoleAndVerifiesWithTheSharedSecret() {
    var clock = new MutableClock();
    var issuer = new ServiceTokenIssuer(SECRET, "job-automation", "job-discovery-service", Duration.ofMinutes(5), clock);
    Jwt jwt = decoder(clock).decode(issuer.token());
    assertThat(jwt.getSubject()).isEqualTo("service:job-discovery-service");
    assertThat(jwt.getClaimAsStringList("roles")).isEqualTo(List.of("SERVICE"));
    assertThat(jwt.getClaimAsStringList("roles")).doesNotContain("ADMIN");
    assertThat(jwt.getExpiresAt()).isAfter(Instant.now());
  }

  @Test
  void theSameTokenIsReusedAndRenewedShortlyBeforeItExpires() {
    var clock = new MutableClock();
    var issuer = new ServiceTokenIssuer(SECRET, "job-automation", "svc", Duration.ofMinutes(5), clock);
    String first = issuer.token();
    clock.advance(Duration.ofMinutes(3));
    assertThat(issuer.token()).isEqualTo(first);
    clock.advance(Duration.ofSeconds(100)); // 4m40s: inside the 30 s renewal window
    assertThat(issuer.token()).isNotEqualTo(first);
  }

  @Test
  void refusesAWeakSecret() {
    org.junit.jupiter.api.Assertions.assertThrows(
        IllegalStateException.class, () -> new ServiceTokenIssuer("change-me", "job-automation", "svc", Duration.ofMinutes(5), Clock.systemUTC()));
  }
}
