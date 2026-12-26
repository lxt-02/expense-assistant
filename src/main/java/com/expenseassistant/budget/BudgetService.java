package com.expenseassistant.budget;

import com.expenseassistant.category.CategoryRepository;
import com.expenseassistant.category.EntryType;
import com.expenseassistant.common.ApiException;
import com.expenseassistant.ledger.LedgerRules;
import java.time.Clock;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Monthly budgets and their warnings (UC-06). */
@Service
@Transactional
public class BudgetService {

    private static final List<Integer> LEVELS = List.of(80, 100);

    /** A budget that has just reached 80% or 100%. */
    public record Alert(Budget budget, int level) {
    }

    private final JdbcClient jdbcClient;
    private final CategoryRepository categoryRepository;
    private final Clock clock;

    public BudgetService(JdbcClient jdbcClient, CategoryRepository categoryRepository, Clock clock) {
        this.jdbcClient = jdbcClient;
        this.categoryRepository = categoryRepository;
        this.clock = clock;
    }

    /** The budgets of the current month, the one for all expenses first. */
    @Transactional(readOnly = true)
    public List<Budget> list(Long userId) {
        YearMonth month = YearMonth.now(clock);
        return jdbcClient.sql("""
                        SELECT budget.id, budget.category_id, category.name AS category_name, budget.amount,
                               (SELECT coalesce(sum(entry.amount), 0)
                                FROM ledger_entries entry
                                WHERE entry.user_id = budget.user_id AND entry.status = 'ACTIVE'
                                  AND entry.type = 'EXPENSE' AND entry.entry_date BETWEEN :from AND :to
                                  AND (budget.category_id IS NULL OR entry.category_id = budget.category_id)
                               ) AS spent
                        FROM budgets budget
                        LEFT JOIN categories category ON category.id = budget.category_id
                        WHERE budget.user_id = :userId
                        ORDER BY budget.category_id NULLS FIRST
                        """)
                .param("userId", userId)
                .param("from", month.atDay(1))
                .param("to", month.atEndOfMonth())
                .query(Budget.class)
                .list();
    }

    /** Creates the budget or replaces its amount. */
    public Budget save(Long userId, Long categoryId, long amount) {
        if (!LedgerRules.isAmountAllowed(amount)) {
            throw ApiException.badRequest("INVALID_ENTRY", "Amount is not allowed");
        }
        if (categoryId != null) {
            categoryRepository.findByIdAndUserId(categoryId, userId)
                    .filter(category -> category.getType() == EntryType.EXPENSE)
                    .orElseThrow(() -> ApiException.badRequest("INVALID_ENTRY", "Choose an expense category"));
        }
        long id = jdbcClient.sql("""
                        INSERT INTO budgets (user_id, category_id, amount)
                        VALUES (:userId, CAST(:categoryId AS BIGINT), :amount)
                        ON CONFLICT ON CONSTRAINT uq_budgets_category DO UPDATE SET amount = excluded.amount
                        RETURNING id
                        """)
                .param("userId", userId)
                .param("categoryId", categoryId)
                .param("amount", amount)
                .query(Long.class)
                .single();
        return list(userId).stream().filter(budget -> budget.id() == id).findFirst().orElseThrow();
    }

    public void delete(Long userId, Long budgetId) {
        int deleted = jdbcClient.sql("DELETE FROM budgets WHERE id = :id AND user_id = :userId")
                .param("id", budgetId)
                .param("userId", userId)
                .update();
        if (deleted == 0) {
            throw ApiException.notFound();
        }
    }

    /**
     * Compares the budgets before and after a message changed the ledger. Each level is returned
     * once per month, even if the total falls and rises again (BR-09).
     */
    public List<Alert> newAlerts(List<Budget> before, List<Budget> after) {
        List<Alert> alerts = new ArrayList<>();
        for (Budget budget : after) {
            long percentBefore = before.stream()
                    .filter(other -> other.id() == budget.id())
                    .mapToLong(Budget::percent)
                    .findFirst()
                    .orElse(0);
            Alert highest = null;
            for (int level : LEVELS) {
                if (percentBefore < level && budget.percent() >= level && isFirstTime(budget, level)) {
                    highest = new Alert(budget, level);
                }
            }
            if (highest != null) {
                alerts.add(highest);
            }
        }
        return alerts;
    }

    private boolean isFirstTime(Budget budget, int level) {
        return jdbcClient.sql("""
                        INSERT INTO budget_alerts (budget_id, month, level) VALUES (:budgetId, :month, :level)
                        ON CONFLICT DO NOTHING
                        """)
                .param("budgetId", budget.id())
                .param("month", YearMonth.now(clock).atDay(1))
                .param("level", level)
                .update() == 1;
    }
}
