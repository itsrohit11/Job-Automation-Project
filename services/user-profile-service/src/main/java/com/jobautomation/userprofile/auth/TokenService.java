package com.jobautomation.userprofile.auth;

import com.jobautomation.common.security.JwtProperties;
import com.jobautomation.common.security.JwtResourceServerConfiguration;
import com.jobautomation.common.web.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Issues short-lived access tokens (JWT, HS256) and rotating opaque refresh tokens. */
@Service
public class TokenService {

  private static final Logger log = LoggerFactory.getLogger(TokenService.class);
  private static final SecureRandom RANDOM = new SecureRandom();

  public record AccessToken(String value, long expiresInSeconds) {}

  /** Result of rotating a refresh token: who it belonged to and the replacement token. */
  public record Rotation(String userId, String newRefreshToken) {}

  private final JwtEncoder encoder;
  private final JwtProperties jwtProperties;
  private final AuthProperties authProperties;
  private final RefreshTokenRepository refreshTokens;
  private final Clock clock;

  public TokenService(
      JwtEncoder encoder,
      JwtProperties jwtProperties,
      AuthProperties authProperties,
      RefreshTokenRepository refreshTokens,
      Clock clock) {
    this.encoder = encoder;
    this.jwtProperties = jwtProperties;
    this.authProperties = authProperties;
    this.refreshTokens = refreshTokens;
    this.clock = clock;
  }

  public AccessToken issueAccessToken(AppUser user) {
    Instant now = clock.instant();
    var ttl = jwtProperties.getJwt().getAccessTtl();
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .issuer(jwtProperties.getJwt().getIssuer())
            .subject(user.getId())
            .issuedAt(now)
            .expiresAt(now.plus(ttl))
            .id(UUID.randomUUID().toString())
            .claim("preferred_username", user.getUsername())
            .claim(JwtResourceServerConfiguration.ROLES_CLAIM, List.of(user.getRole()))
            .build();
    String token =
        encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    return new AccessToken(token, ttl.toSeconds());
  }

  /** Creates a new refresh token for the user and returns its raw value (shown once, never stored). */
  @Transactional
  public String issueRefreshToken(String userId) {
    byte[] bytes = new byte[32];
    RANDOM.nextBytes(bytes);
    String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    Instant expires = clock.instant().plus(authProperties.getRefreshTtl());
    refreshTokens.save(new RefreshToken(userId, hash(raw), expires));
    return raw;
  }

  /**
   * Exchanges a refresh token for a new one. Each token works once: presenting a token that was
   * already used suggests theft, so every token of that user is revoked.
   */
  @Transactional(noRollbackFor = ApiException.class)
  public Rotation rotate(String rawToken) {
    Instant now = clock.instant();
    RefreshToken stored =
        refreshTokens
            .findByTokenHash(hash(rawToken))
            .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN", "Refresh token is invalid"));

    if (stored.isRevoked()) {
      int revoked = refreshTokens.revokeAllForUser(stored.getUserId(), now);
      log.atWarn()
          .addKeyValue("userId", stored.getUserId())
          .addKeyValue("revokedTokens", revoked)
          .log("Refresh token reuse detected: all refresh tokens of the user were revoked");
      throw new ApiException(HttpStatus.UNAUTHORIZED, "REFRESH_TOKEN_REUSED", "Refresh token was already used. Please sign in again.");
    }
    if (stored.isExpired(now)) {
      throw new ApiException(HttpStatus.UNAUTHORIZED, "REFRESH_TOKEN_EXPIRED", "Refresh token expired. Please sign in again.");
    }
    stored.revoke(now);
    refreshTokens.save(stored);
    return new Rotation(stored.getUserId(), issueRefreshToken(stored.getUserId()));
  }

  @Transactional
  public void revoke(String rawToken) {
    refreshTokens.findByTokenHash(hash(rawToken)).ifPresent(t -> {
      t.revoke(clock.instant());
      refreshTokens.save(t);
    });
  }

  static String hash(String raw) {
    try {
      byte[] digest = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is not available", e);
    }
  }
}
