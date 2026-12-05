package com.versestudio.ai.application;

import java.math.BigDecimal;
import java.time.YearMonth;

/**
 * This month's companion usage, for Settings.
 *
 * @param available false when no OpenAI key is configured
 * @param month     the calendar month (UTC) the budget applies to
 * @param calls     model calls made this month
 */
public record UsageSummary(boolean available, YearMonth month, long calls, BigDecimal spentUsd,
                           BigDecimal budgetUsd, boolean budgetReached) {
}
