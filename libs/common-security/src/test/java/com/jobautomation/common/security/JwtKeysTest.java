package com.jobautomation.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class JwtKeysTest {

  @Test
  void acceptsASecretOfAtLeast32Bytes() {
    var key = JwtKeys.fromSecret("0123456789abcdef0123456789abcdef");
    assertThat(key.getAlgorithm()).isEqualTo("HmacSHA256");
    assertThat(key.getEncoded()).hasSize(32);
  }

  @Test
  void refusesAMissingSecret() {
    assertThatThrownBy(() -> JwtKeys.fromSecret(null)).isInstanceOf(IllegalStateException.class).hasMessageContaining("not set");
    assertThatThrownBy(() -> JwtKeys.fromSecret("  ")).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void refusesAShortSecret() {
    assertThatThrownBy(() -> JwtKeys.fromSecret("too-short")).isInstanceOf(IllegalStateException.class).hasMessageContaining("too short");
  }

  @Test
  void refusesThePlaceholderFromTheExampleFile() {
    assertThatThrownBy(() -> JwtKeys.fromSecret("change-me-jwt-secret-at-least-32-characters-long"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("placeholder");
  }
}
