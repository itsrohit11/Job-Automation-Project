package com.jobautomation.common.logging;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.support.SpringFactoriesLoader;
import org.springframework.boot.logging.structured.StructuredLoggingJsonMembersCustomizer;

class SecretMaskerTest {

  @Test
  void masksPasswordsInKeyValueAndJsonForms() {
    assertThat(SecretMasker.mask("login failed password=Sup3rSecret! for user"))
        .doesNotContain("Sup3rSecret")
        .contains("password=****");
    assertThat(SecretMasker.mask("{\"password\":\"Sup3rSecret!\",\"user\":\"rohit\"}"))
        .doesNotContain("Sup3rSecret")
        .contains("\"user\":\"rohit\"");
  }

  @Test
  void masksBearerAndBasicTokens() {
    assertThat(SecretMasker.mask("Authorization: Bearer abcdef1234567890xyz"))
        .doesNotContain("abcdef1234567890xyz");
    assertThat(SecretMasker.mask("header Basic dXNlcjpwYXNzd29yZA=="))
        .doesNotContain("dXNlcjpwYXNzd29yZA==");
  }

  @Test
  void masksJwtsAndAnthropicApiKeys() {
    String jwt = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.dozjgNryP4J3jVmNHl0w5N_XgL0n3I9PlFUP0THsR8U";
    assertThat(SecretMasker.mask("token was " + jwt)).doesNotContain(jwt);
    assertThat(SecretMasker.mask("key sk-ant-api03-AbCdEf123456_xyz used"))
        .doesNotContain("sk-ant-api03");
  }

  @Test
  void masksWholeCookieHeaders() {
    assertThat(SecretMasker.mask("Cookie: JSESSIONID=abc123; theme=dark; other=1"))
        .doesNotContain("abc123")
        .doesNotContain("theme=dark");
  }

  @Test
  void partiallyMasksEmailAddresses() {
    assertThat(SecretMasker.mask("sent to jainrohit@example.com ok"))
        .contains("j***@example.com")
        .doesNotContain("jainrohit");
  }

  @Test
  void leavesOrdinaryTextAndNullsUntouched() {
    assertThat(SecretMasker.mask("Discovery run 42 finished: 17 jobs, 3 duplicates"))
        .isEqualTo("Discovery run 42 finished: 17 jobs, 3 duplicates");
    assertThat(SecretMasker.mask(null)).isNull();
    assertThat(SecretMasker.mask("")).isEmpty();
  }

  @Test
  void customizerIsRegisteredForStructuredLogging() {
    var customizers =
        SpringFactoriesLoader.forDefaultResourceLocation(getClass().getClassLoader())
            .load(StructuredLoggingJsonMembersCustomizer.class);
    assertThat(customizers).anyMatch(MaskingJsonCustomizer.class::isInstance);
  }
}
