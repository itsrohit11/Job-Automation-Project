package com.jobautomation.common.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.nimbusds.jose.proc.SecurityContext;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Mints the short-lived token one service presents when it calls another ({@code /api/v1/internal/**}).
 * It is signed with the same shared secret as user tokens (decision D-22) but carries the {@code SERVICE}
 * role only: user endpoints require {@code ADMIN}, so a service token cannot be used on them, and a user
 * token cannot be used on internal endpoints. The token is reused until shortly before it expires.
 */
public class ServiceTokenIssuer {

  public static final String SERVICE_ROLE = "SERVICE";
  public static final String SUBJECT_PREFIX = "service:";
  private static final Duration RENEW_BEFORE_EXPIRY = Duration.ofSeconds(30);

  private final JwtEncoder encoder;
  private final String issuer;
  private final String subject;
  private final Duration ttl;
  private final Clock clock;

  private String cached;
  private Instant cachedExpiry = Instant.EPOCH;

  public ServiceTokenIssuer(String secret, String issuer, String serviceName, Duration ttl, Clock clock) {
    SecretKey key = JwtKeys.fromSecret(secret);
    this.encoder = new NimbusJwtEncoder(new ImmutableSecret<SecurityContext>(key));
    this.issuer = issuer;
    this.subject = SUBJECT_PREFIX + serviceName;
    this.ttl = ttl;
    this.clock = clock;
  }

  public synchronized String token() {
    Instant now = clock.instant();
    if (cached == null || now.isAfter(cachedExpiry.minus(RENEW_BEFORE_EXPIRY))) {
      JwtClaimsSet claims =
          JwtClaimsSet.builder()
              .issuer(issuer)
              .subject(subject)
              .issuedAt(now)
              .expiresAt(now.plus(ttl))
              .id(UUID.randomUUID().toString())
              .claim(JwtResourceServerConfiguration.ROLES_CLAIM, List.of(SERVICE_ROLE))
              .build();
      cached = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
      cachedExpiry = now.plus(ttl);
    }
    return cached;
  }
}
