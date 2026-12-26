package com.jobautomation.userprofile.auth;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.jobautomation.common.security.JwtKeys;
import com.jobautomation.common.security.JwtProperties;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.nimbusds.jose.proc.SecurityContext;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import javax.crypto.SecretKey;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/** Real JWT encoder/decoder and BCrypt with a controllable clock; repositories are in-memory stand-ins. */
final class AuthTestSupport {

  static final String SECRET = "unit-test-secret-0123456789-abcdefghijkl";

  static final class MutableClock extends Clock {
    private Instant now = Instant.now(); // JWT validation uses the real clock, so start from the real time

    void advance(Duration d) {
      now = now.plus(d);
    }

    @Override
    public java.time.ZoneId getZone() {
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

  final MutableClock clock = new MutableClock();
  final AuthProperties authProperties = new AuthProperties();
  final JwtProperties jwtProperties = new JwtProperties();
  final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);
  final SecretKey key;
  final JwtEncoder encoder;
  final JwtDecoder decoder;
  final Map<String, RefreshToken> tokenStore = new HashMap<>();
  final Map<String, AppUser> userStore = new HashMap<>();
  final RefreshTokenRepository refreshRepo = mock(RefreshTokenRepository.class);
  final AppUserRepository userRepo = mock(AppUserRepository.class);

  AuthTestSupport() {
    jwtProperties.getJwt().setSecret(SECRET);
    key = JwtKeys.fromSecret(SECRET);
    encoder = new NimbusJwtEncoder(new ImmutableSecret<SecurityContext>(key));
    decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();

    when(refreshRepo.save(any(RefreshToken.class)))
        .thenAnswer(inv -> {
          RefreshToken t = inv.getArgument(0);
          tokenStore.put(t.getTokenHash(), t);
          return t;
        });
    when(refreshRepo.findByTokenHash(anyString()))
        .thenAnswer(inv -> Optional.ofNullable(tokenStore.get(inv.<String>getArgument(0))));
    when(refreshRepo.revokeAllForUser(anyString(), any(Instant.class)))
        .thenAnswer(inv -> {
          int n = 0;
          for (RefreshToken t : tokenStore.values()) {
            if (t.getUserId().equals(inv.getArgument(0)) && !t.isRevoked()) {
              t.revoke(inv.getArgument(1));
              n++;
            }
          }
          return n;
        });

    when(userRepo.save(any(AppUser.class)))
        .thenAnswer(inv -> {
          AppUser u = inv.getArgument(0);
          userStore.put(u.getId(), u);
          return u;
        });
    when(userRepo.findById(anyString())).thenAnswer(inv -> Optional.ofNullable(userStore.get(inv.<String>getArgument(0))));
    when(userRepo.findByUsername(anyString()))
        .thenAnswer(inv -> userStore.values().stream().filter(u -> u.getUsername().equals(inv.getArgument(0))).findFirst());
  }

  TokenService tokenService() {
    return new TokenService(encoder, jwtProperties, authProperties, refreshRepo, clock);
  }

  AuthService authService() {
    return new AuthService(userRepo, tokenService(), passwordEncoder, authProperties, clock);
  }

  AppUser addUser(String username, String password) {
    AppUser user = new AppUser(username, passwordEncoder.encode(password), AppUser.ROLE_ADMIN);
    userStore.put(user.getId(), user);
    return user;
  }
}
