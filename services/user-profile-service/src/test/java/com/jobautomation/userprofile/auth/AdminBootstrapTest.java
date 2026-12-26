package com.jobautomation.userprofile.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class AdminBootstrapTest {

  private final AppUserRepository users = mock(AppUserRepository.class);
  private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);

  private AdminBootstrap bootstrap(String username, String password) {
    AuthProperties props = new AuthProperties();
    props.getAdmin().setUsername(username);
    props.getAdmin().setPassword(password);
    return new AdminBootstrap(users, encoder, props);
  }

  @Test
  void createsTheAdministratorWithAHashedPasswordWhenNoUserExists() {
    when(users.count()).thenReturn(0L);
    bootstrap("rohit", "a-long-enough-password").run(null);

    ArgumentCaptor<AppUser> saved = ArgumentCaptor.forClass(AppUser.class);
    verify(users).save(saved.capture());
    assertThat(saved.getValue().getUsername()).isEqualTo("rohit");
    assertThat(saved.getValue().getRole()).isEqualTo("ADMIN");
    assertThat(saved.getValue().getPasswordHash()).startsWith("$2").doesNotContain("a-long-enough-password");
    assertThat(encoder.matches("a-long-enough-password", saved.getValue().getPasswordHash())).isTrue();
  }

  @Test
  void doesNothingWhenAUserAlreadyExists() {
    when(users.count()).thenReturn(1L);
    bootstrap("rohit", "").run(null);
    verify(users, never()).save(any());
  }

  @Test
  void refusesAMissingPlaceholderOrShortPassword() {
    when(users.count()).thenReturn(0L);
    assertThatThrownBy(() -> bootstrap("rohit", "").run(null)).isInstanceOf(IllegalStateException.class).hasMessageContaining("not set");
    assertThatThrownBy(() -> bootstrap("rohit", "change-me-admin-password").run(null)).hasMessageContaining("placeholder");
    assertThatThrownBy(() -> bootstrap("rohit", "short").run(null)).hasMessageContaining("at least 12");
    assertThatThrownBy(() -> bootstrap(" ", "a-long-enough-password").run(null)).hasMessageContaining("APP_ADMIN_USERNAME");
    verify(users, never()).save(any());
  }
}
