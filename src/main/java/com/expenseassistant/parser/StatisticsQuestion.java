package com.expenseassistant.parser;

import com.expenseassistant.category.Category;
import com.expenseassistant.category.EntryType;
import java.time.LocalDate;

/**
 * A question about the ledger that the bot can answer (SRS 7.3).
 *
 * @param comparedWith only for {@link Kind#COMPARISON}
 * @param category     null for all categories
 * @param type         null for both expenses and income
 */
public record StatisticsQuestion(Kind kind, Period period, Period comparedWith, Category category, EntryType type) {

    public enum Kind {
        TOTAL,
        TOP_CATEGORY,
        COMPARISON,
        BUDGET_LEFT
    }

    /** Fills in what the question leaves open. {@code period} and {@code comparedWith} may be null. */
    public static StatisticsQuestion of(
            Kind kind, Period period, Period comparedWith, Category category, EntryType type, LocalDate today) {
        Period first = period == null ? Period.thisMonth(today) : period;
        Period second = null;
        if (kind == Kind.COMPARISON) {
            second = comparedWith == null || comparedWith.equals(first) ? first.previous(today) : comparedWith;
        }
        return new StatisticsQuestion(kind, first, second, category, category == null ? type : category.getType());
    }
}
