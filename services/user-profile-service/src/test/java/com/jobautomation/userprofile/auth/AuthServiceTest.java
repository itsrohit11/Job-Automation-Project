package com.jobautomation.userprofile.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jobautomation.common.web.ApiException;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;

class AuthServiceTest {

  private final AuthTestSupport t = new AuthTestSupport();

  private static ApiException apiError(Runnable action) {
    try {
      action.run();
    } catch (ApiException e) {
      return e;
    }
    throw new AssertionError("expected an ApiException");
  }

  @Test
  void loginIssuesAVerifiableJwtWithSubjectRoleAndExpiry() {
    AppUser user = t.addUser("rohit", "correct-horse-battery");
    AuthService.TokenPair pair = t.authService().login("rohit", "correct-horse-battery");

    Jwt jwt = t.decoder.decode(pair.accessToken());
    assertThat(jwt.getSubject()).isEqualTo(user.getId());
    assertThat(jwt.getClaimAsString("iss")).isEqualTo("job-automation");
    assertThat(jwt.<List<String>>getClaim("roles")).containsExactly("ADMIN");
    assertThat(jwt.getClaimAsString("preferred_username")).isEqualTo("rohit");
    assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(Duration.ofMinutes(30));
    assertThat(pair.tokenType()).isEqualTo("Bearer");
    assertThat(pair.expiresIn()).isEqualTo(1800);
    assertThat(pair.refreshToken()).hasSizeGreaterThan(30);
  }

  @Test
  void aTokenSignedWithAnotherSecretIsRejected() throws Exception {
    t.addUser("rohit", "correct-horse-battery");
    String token = t.authService().login("rohit", "correct-horse-battery").accessToken();
    var other =
        org.springframework.security.oauth2.jwt.NimbusJwtDecoder.withSecretKey(
                com.jobautomation.common.security.JwtKeys.fromSecret("a-completely-different-secret-0123456789"))
            .macAlgorithm(org.springframework.security.oauth2.jose.jws.MacAlgorithm.HS256)
            .build();
    assertThatThrownBy(() -> other.decode(token)).isInstanceOf(JwtException.class);
  }

  @Test
  void wrongPasswordAndUnknownUserGiveTheSameError() {
    t.addUser("rohit", "correct-horse-battery");
    ApiException wrong = apiError(() -> t.authService().login("rohit", "nope"));
    ApiException unknown = apiError(() -> t.authService().login("nobody", "nope"));
    assertThat(wrong.getCode()).isEqualTo("INVALID_CREDENTIALS");
    assertThat(unknown.getCode()).isEqualTo("INVALID_CREDENTIALS");
    assertThat(wrong.getMessage()).isEqualTo(unknown.getMessage());
    assertThat(wrong.getStatus().value()).isEqualTo(401);
  }

  @Test
  void accountLocksAfterFiveFailuresEvenForTheRightPasswordThenUnlocksAfterTheLockTime() {
    t.addUser("rohit", "correct-horse-battery");
    AuthService service = t.authService();
    for (int i = 0; i < 5; i++) {
      apiError(() -> service.login("rohit", "wrong"));
    }
    ApiException locked = apiError(() -> service.login("rohit", "correct-horse-battery"));
    assertThat(locked.getCode()).isEqualTo("ACCOUNT_LOCKED");
    assertThat(locked.getStatus().value()).isEqualTo(429);

    t.clock.advance(Duration.ofMinutes(16));
    assertThat(service.login("rohit", "correct-horse-battery").accessToken()).isNotBlank();
  }

  @Test
  void aSuccessfulLoginResetsTheFailureCount() {
    AppUser user = t.addUser("rohit", "correct-horse-battery");
    AuthService service = t.authService();
    for (int i = 0; i < 4; i++) {
      apiError(() -> service.login("rohit", "wrong"));
    }
    assertThat(user.getFailedAttempts()).isEqualTo(4);
    service.login("rohit", "correct-horse-battery");
    assertThat(user.getFailedAttempts()).isZero();
  }

  @Test
  void refreshRotatesTheTokenAndTheOldOneStopsWorking() {
    t.addUser("rohit", "correct-horse-battery");
    AuthService service = t.authService();
    AuthService.TokenPair first = service.login("rohit", "correct-horse-battery");

    AuthService.TokenPair second = service.refresh(first.refreshToken());
    assertThat(second.refreshToken()).isNotEqualTo(first.refreshToken());
    assertThat(t.decoder.decode(second.accessToken()).getSubject()).isNotBlank();

    ApiException reuse = apiError(() -> service.refresh(first.refreshToken()));
    assertThat(reuse.getCode()).isEqualTo("REFRESH_TOKEN_REUSED");
  }

  @Test
  void reusingAnOldRefreshTokenRevokesTheWholeFamily() {
    t.addUser("rohit", "correct-horse-battery");
    AuthService service = t.authService();
    AuthService.TokenPair first = service.login("rohit", "correct-horse-battery");
    AuthService.TokenPair second = service.refresh(first.refreshToken());

    apiError(() -> service.refresh(first.refreshToken())); // theft signal
    ApiException newest = apiError(() -> service.refresh(second.refreshToken()));
    assertThat(newest.getCode()).isEqualTo("REFRESH_TOKEN_REUSED");
  }

  @Test
  void expiredRefreshTokensAreRejected() {
    t.addUser("rohit", "correct-horse-battery");
    AuthService service = t.authService();
    AuthService.TokenPair pair = service.login("rohit", "correct-horse-battery");
    t.clock.advance(Duration.ofDays(8));
    assertThat(apiError(() -> service.refresh(pair.refreshToken())).getCode()).isEqualTo("REFRESH_TOKEN_EXPIRED");
  }

  @Test
  void logoutRevokesTheRefreshToken() {
    t.addUser("rohit", "correct-horse-battery");
    AuthService service = t.authService();
    AuthService.TokenPair pair = service.login("rohit", "correct-horse-battery");
    service.logout(pair.refreshToken());
    assertThat(apiError(() -> service.refresh(pair.refreshToken())).getCode()).isEqualTo("REFRESH_TOKEN_REUSED");
  }

  @Test
  void garbageRefreshTokensAreInvalid() {
    assertThat(apiError(() -> t.authService().refresh("garbage")).getCode()).isEqualTo("INVALID_REFRESH_TOKEN");
  }

  @Test
  void refreshTokensAreStoredOnlyAsHashes() {
    t.addUser("rohit", "correct-horse-battery");
    AuthService.TokenPair pair = t.authService().login("rohit", "correct-horse-battery");
    assertThat(t.tokenStore).doesNotContainKey(pair.refreshToken());
    assertThat(t.tokenStore.keySet()).allMatch(h -> h.matches("^[0-9a-f]{64}$"));
  }
}
