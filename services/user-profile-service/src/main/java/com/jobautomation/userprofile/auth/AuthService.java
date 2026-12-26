package com.jobautomation.userprofile.auth;

import com.jobautomation.common.web.ApiException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

  private static final Logger log = LoggerFactory.getLogger(AuthService.class);

  public record TokenPair(String accessToken, String refreshToken, String tokenType, long expiresIn) {}

  public record UserInfo(String id, String username, String role) {}

  private final AppUserRepository users;
  private final TokenService tokens;
  private final PasswordEncoder passwordEncoder;
  private final AuthProperties properties;
  private final Clock clock;
  /** Compared against when the username is unknown, so response time does not reveal which names exist. */
  private final String dummyHash;

  public AuthService(
      AppUserRepository users,
      TokenService tokens,
      PasswordEncoder passwordEncoder,
      AuthProperties properties,
      Clock clock) {
    this.users = users;
    this.tokens = tokens;
    this.passwordEncoder = passwordEncoder;
    this.properties = properties;
    this.clock = clock;
    this.dummyHash = passwordEncoder.encode("not-a-real-password");
  }

  /** Failed attempts must be saved even though an exception is thrown, hence noRollbackFor. */
  @Transactional(noRollbackFor = ApiException.class)
  public TokenPair login(String username, String password) {
    Instant now = clock.instant();
    AppUser user = users.findByUsername(username).orElse(null);

    if (user == null || !user.isEnabled()) {
      passwordEncoder.matches(password, dummyHash);
      log.atWarn().log("Login failed: unknown or disabled account");
      throw invalidCredentials();
    }
    if (user.isLocked(now)) {
      long minutes = Math.max(1, Duration.between(now, user.getLockedUntil()).toMinutes() + 1);
      log.atWarn().addKeyValue("userId", user.getId()).log("Login rejected: account is locked");
      throw new ApiException(
          HttpStatus.TOO_MANY_REQUESTS, "ACCOUNT_LOCKED", "Too many failed attempts. Try again in about " + minutes + " minute(s).");
    }
    if (!passwordEncoder.matches(password, user.getPasswordHash())) {
      user.registerFailure(properties.getMaxFailedAttempts(), properties.getLockDuration(), now);
      users.save(user);
      log.atWarn()
          .addKeyValue("userId", user.getId())
          .addKeyValue("locked", user.isLocked(now))
          .log("Login failed: wrong password");
      throw invalidCredentials();
    }

    user.registerSuccess(now);
    users.save(user);
    log.atInfo().addKeyValue("userId", user.getId()).log("Login succeeded");
    return pair(user, tokens.issueRefreshToken(user.getId()));
  }

  @Transactional(noRollbackFor = ApiException.class)
  public TokenPair refresh(String refreshToken) {
    TokenService.Rotation rotation = tokens.rotate(refreshToken);
    AppUser user =
        users
            .findById(rotation.userId())
            .filter(AppUser::isEnabled)
            .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN", "Refresh token is invalid"));
    log.atInfo().addKeyValue("userId", user.getId()).log("Access token refreshed");
    return pair(user, rotation.newRefreshToken());
  }

  public void logout(String refreshToken) {
    tokens.revoke(refreshToken);
  }

  @Transactional(readOnly = true)
  public UserInfo me(String userId) {
    AppUser user =
        users.findById(userId).orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Unknown user"));
    return new UserInfo(user.getId(), user.getUsername(), user.getRole());
  }

  private TokenPair pair(AppUser user, String refreshToken) {
    TokenService.AccessToken access = tokens.issueAccessToken(user);
    return new TokenPair(access.value(), refreshToken, "Bearer", access.expiresInSeconds());
  }

  private static ApiException invalidCredentials() {
    return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid username or password");
  }
}
