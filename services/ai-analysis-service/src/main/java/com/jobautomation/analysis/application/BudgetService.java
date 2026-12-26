package com.jobautomation.analysis.application;

import com.jobautomation.analysis.config.AiProperties;
import com.jobautomation.analysis.domain.ClaudeCall;
import com.jobautomation.analysis.domain.Repositories;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.YearMonth;
import java.time.ZoneOffset;
import org.springframework.stereotype.Service;

/**
 * The monthly spending cap. Spending is the sum of the ledger ({@code claude_call}) for the current UTC month;
 * before every call the worst-case cost of that call is added, and the call is not made if the cap would be passed.
 */
@Service
public class BudgetService {

  public record Usage(String period, BigDecimal spentUsd, BigDecimal budgetUsd, BigDecimal remainingUsd, long calls, long inputTokens, long outputTokens, boolean exhausted) {}

  /** Characters per token used for the worst-case estimate (real text is about 4; 2.5 over-estimates on purpose). */
  static final double CHARS_PER_TOKEN = 2.5;
  /** Tokens for the output schema that is added to the request. */
  static final int SCHEMA_TOKENS = 900;

  private static final BigDecimal MILLION = new BigDecimal("1000000");

  private final Repositories.ClaudeCallRepository calls;
  private final AiProperties props;
  private final Clock clock;

  public BudgetService(Repositories.ClaudeCallRepository calls, AiProperties props, Clock clock) {
    this.calls = calls;
    this.props = props;
    this.clock = clock;
  }

  public String period() {
    return YearMonth.now(clock.withZone(ZoneOffset.UTC)).toString();
  }

  public BigDecimal spent() {
    return calls.spent(period());
  }

  public Usage usage() {
    String period = period();
    BigDecimal spent = calls.spent(period);
    BigDecimal budget = props.getMonthlyBudgetUsd();
    BigDecimal remaining = budget.subtract(spent).max(BigDecimal.ZERO);
    return new Usage(period, spent, budget, remaining, calls.calls(period), calls.inputTokens(period), calls.outputTokens(period), spent.compareTo(budget) >= 0);
  }

  /** Highest this call could cost: estimated input plus the full output allowance. */
  public BigDecimal worstCase(int requestChars) {
    long inputTokens = (long) Math.ceil(requestChars / CHARS_PER_TOKEN) + SCHEMA_TOKENS;
    return cost(inputTokens, props.getMaxOutputTokens());
  }

  /** False when this call could take the month over the cap. */
  public boolean canAfford(int requestChars) {
    return spent().add(worstCase(requestChars)).compareTo(props.getMonthlyBudgetUsd()) <= 0;
  }

  public BigDecimal cost(long inputTokens, long outputTokens) {
    return BigDecimal.valueOf(inputTokens).multiply(props.getInputUsdPerMTok()).add(BigDecimal.valueOf(outputTokens).multiply(props.getOutputUsdPerMTok())).divide(MILLION, 6, RoundingMode.HALF_UP);
  }

  /** Writes the ledger entry for a call that reached the API. */
  public ClaudeCall record(String analysisId, long inputTokens, long outputTokens, String stopReason, long durationMs, boolean success) {
    return calls.save(new ClaudeCall(period(), analysisId, props.getModel(), inputTokens, outputTokens, cost(inputTokens, outputTokens), stopReason, 200, durationMs, success));
  }
}
