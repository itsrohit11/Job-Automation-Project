package com.jobautomation.analysis.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class ApiKeyGuardTest {

  @Test
  void refusesAnEmptyKey() {
    assertThatThrownBy(() -> ApiKeyGuard.check("")).isInstanceOf(IllegalStateException.class).hasMessageContaining("ANTHROPIC_API_KEY").hasMessageContaining("empty");
    assertThatThrownBy(() -> ApiKeyGuard.check(null)).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> ApiKeyGuard.check("   ")).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void refusesPlaceholdersAndShortValuesWithoutEchoingThem() {
    for (String bad : new String[] {"change-me-anthropic-key-0000", "your-key-here-please-0000", "sk-ant-xxxxxxxxxxxxxxxxxxxx", "<paste key here please>", "tiny-key"}) {
      assertThatThrownBy(() -> ApiKeyGuard.check(bad)).isInstanceOf(IllegalStateException.class).message().doesNotContain(bad);
    }
  }

  @Test
  void acceptsAKeyShapedValue() {
    assertThatCode(() -> ApiKeyGuard.check("sk-ant-api03-Zk3Qw9fT2mXb7LpR8vNc4HdJ6yUe1AaS")).doesNotThrowAnyException();
  }

  @Test
  void requiresAPositiveBudget() {
    AiProperties props = new AiProperties();
    props.setApiKey("sk-ant-api03-Zk3Qw9fT2mXb7LpR8vNc4HdJ6yUe1AaS");
    props.setMonthlyBudgetUsd(BigDecimal.ZERO);
    assertThatThrownBy(() -> new ApiKeyGuard(props).afterPropertiesSet()).isInstanceOf(IllegalStateException.class).hasMessageContaining("BUDGET");
    props.setMonthlyBudgetUsd(new BigDecimal("10"));
    assertThatCode(() -> new ApiKeyGuard(props).afterPropertiesSet()).doesNotThrowAnyException();
  }

  @Test
  void propertiesNeverPrintTheKey() {
    AiProperties props = new AiProperties();
    props.setApiKey("sk-ant-api03-Zk3Qw9fT2mXb7LpR8vNc4HdJ6yUe1AaS");
    assertThat(props.toString()).doesNotContain("Zk3Qw9").contains("****");
  }
}
