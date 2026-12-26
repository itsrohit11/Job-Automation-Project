package com.jobautomation.analysis.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.jobautomation.analysis.config.AiProperties;
import com.jobautomation.analysis.domain.Repositories;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class BudgetServiceTest {

  private final Repositories.ClaudeCallRepository repo = mock(Repositories.ClaudeCallRepository.class);
  private final AiProperties props = new AiProperties();
  private final Clock clock = Clock.fixed(Instant.parse("2026-11-14T10:00:00Z"), ZoneOffset.UTC);
  private final BudgetService budget = new BudgetService(repo, props, clock);

  @Test
  void periodIsTheUtcMonth() {
    assertThat(budget.period()).isEqualTo("2026-11");
    assertThat(new BudgetService(repo, props, Clock.fixed(Instant.parse("2026-12-01T00:00:00Z"), ZoneOffset.UTC)).period()).isEqualTo("2026-12");
  }

  @Test
  void costUsesThePricePerMillionTokens() {
    // Haiku 5.5: $0.10 in / $0.50 out per million tokens
    assertThat(budget.cost(3000, 800)).isEqualByComparingTo("0.000700");
    assertThat(budget.cost(1_000_000, 1_000_000)).isEqualByComparingTo("0.60");
  }

  @Test
  void aCallThatWouldPassTheCapIsNotAllowed() {
    when(repo.spent(anyString())).thenReturn(new BigDecimal("9.9999"));
    assertThat(budget.canAfford(30_000)).isFalse();
    when(repo.spent(anyString())).thenReturn(new BigDecimal("1.00"));
    assertThat(budget.canAfford(30_000)).isTrue();
    when(repo.spent(anyString())).thenReturn(new BigDecimal("10.00"));
    assertThat(budget.canAfford(10)).isFalse();
  }

  @Test
  void usageReportsRemainingAndExhaustion() {
    when(repo.spent(anyString())).thenReturn(new BigDecimal("10.250000"));
    when(repo.calls(anyString())).thenReturn(40L);
    var usage = budget.usage();
    assertThat(usage.exhausted()).isTrue();
    assertThat(usage.remainingUsd()).isEqualByComparingTo("0");
    assertThat(usage.budgetUsd()).isEqualByComparingTo("10");
  }

  @Test
  void worstCaseIsFarBelowACentOnHaiku() {
    assertThat(budget.worstCase(30_000)).isLessThan(new BigDecimal("0.02"));
  }
}
