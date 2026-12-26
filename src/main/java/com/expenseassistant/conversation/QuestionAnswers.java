package com.expenseassistant.conversation;

import com.expenseassistant.budget.Budget;
import com.expenseassistant.budget.BudgetService;
import com.expenseassistant.parser.Period;
import com.expenseassistant.parser.StatisticsQuestion;
import com.expenseassistant.statistics.Statistics;
import com.expenseassistant.statistics.Statistics.CategoryTotal;
import com.expenseassistant.statistics.Statistics.Filter;
import com.expenseassistant.statistics.Statistics.Summary;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Answers questions about the ledger (UC-05). All amounts come from the database. */
@Component
class QuestionAnswers {

    private final Statistics statistics;
    private final BudgetService budgetService;

    QuestionAnswers(Statistics statistics, BudgetService budgetService) {
        this.statistics = statistics;
        this.budgetService = budgetService;
    }

    String answer(Long userId, StatisticsQuestion question) {
        return switch (question.kind()) {
            case TOTAL -> {
                Summary total = summary(userId, question, question.period());
                yield total.count() == 0
                        ? QuestionTexts.noEntries(question)
                        : QuestionTexts.total(question, total);
            }
            case TOP_CATEGORY -> {
                List<CategoryTotal> totals = statistics.expensesByCategory(
                        userId, question.period().from(), question.period().to());
                yield totals.isEmpty()
                        ? QuestionTexts.noEntries(question)
                        : QuestionTexts.topCategory(question.period(), totals);
            }
            case COMPARISON -> {
                Summary first = summary(userId, question, question.period());
                Summary second = summary(userId, question, question.comparedWith());
                yield first.count() + second.count() == 0
                        ? QuestionTexts.noEntriesInBoth(question)
                        : QuestionTexts.comparison(question, first, second);
            }
            case BUDGET_LEFT -> {
                Long categoryId = question.category() == null ? null : question.category().getId();
                Optional<Budget> budget = budgetService.list(userId).stream()
                        .filter(candidate -> Objects.equals(candidate.categoryId(), categoryId))
                        .findFirst();
                yield budget.map(QuestionTexts::budgetLeft)
                        .orElseGet(() -> QuestionTexts.noBudget(question.category()));
            }
        };
    }

    private Summary summary(Long userId, StatisticsQuestion question, Period period) {
        Long categoryId = question.category() == null ? null : question.category().getId();
        return statistics.summary(userId, new Filter(period.from(), period.to(), categoryId, question.type()));
    }
}
