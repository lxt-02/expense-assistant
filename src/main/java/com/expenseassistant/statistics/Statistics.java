package com.expenseassistant.statistics;

import com.expenseassistant.category.EntryType;
import java.sql.Types;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Sums of active entries. The web pages and the bot use the same queries, so their numbers agree. */
@Repository
@Transactional(readOnly = true)
public class Statistics {

    /** All dates are inclusive. Null for {@code from}, {@code to}, {@code categoryId} and {@code type}: no limit. */
    public record Filter(LocalDate from, LocalDate to, Long categoryId, EntryType type) {
    }

    public record Summary(long expense, long income, long count) {
    }

    public record DayTotal(LocalDate date, long expense, long income) {
    }

    public record CategoryTotal(long categoryId, String categoryName, long amount) {
    }

    public record MonthTotal(YearMonth month, long expense, long income) {
    }

    private final JdbcClient jdbcClient;

    public Statistics(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public Summary summary(Long userId, Filter filter) {
        return jdbcClient.sql("""
                        SELECT coalesce(sum(amount) FILTER (WHERE type = 'EXPENSE'), 0) AS expense,
                               coalesce(sum(amount) FILTER (WHERE type = 'INCOME'), 0) AS income,
                               count(*) AS count
                        FROM ledger_entries
                        WHERE user_id = :userId AND status = 'ACTIVE'
                          AND (CAST(:from AS DATE) IS NULL OR entry_date >= :from)
                          AND (CAST(:to AS DATE) IS NULL OR entry_date <= :to)
                          AND (CAST(:categoryId AS BIGINT) IS NULL OR category_id = :categoryId)
                          AND (CAST(:type AS VARCHAR) IS NULL OR type = :type)
                        """)
                .param("userId", userId)
                .param("from", filter.from(), Types.DATE)
                .param("to", filter.to(), Types.DATE)
                .param("categoryId", filter.categoryId(), Types.BIGINT)
                .param("type", filter.type() == null ? null : filter.type().name(), Types.VARCHAR)
                .query(Summary.class)
                .single();
    }

    /** One element for every day of the month, also for days without entries. */
    public List<DayTotal> daily(Long userId, YearMonth month) {
        return jdbcClient.sql("""
                        SELECT day::date AS date,
                               coalesce(sum(amount) FILTER (WHERE type = 'EXPENSE'), 0) AS expense,
                               coalesce(sum(amount) FILTER (WHERE type = 'INCOME'), 0) AS income
                        FROM generate_series(CAST(:first AS DATE), CAST(:last AS DATE), INTERVAL '1 day') day
                        LEFT JOIN ledger_entries entry
                            ON entry.entry_date = day::date AND entry.user_id = :userId AND entry.status = 'ACTIVE'
                        GROUP BY day
                        ORDER BY day
                        """)
                .param("userId", userId)
                .param("first", month.atDay(1))
                .param("last", month.atEndOfMonth())
                .query(DayTotal.class)
                .list();
    }

    /** Expenses per category, the highest first. */
    public List<CategoryTotal> expensesByCategory(Long userId, LocalDate from, LocalDate to) {
        return jdbcClient.sql("""
                        SELECT category.id AS category_id, category.name AS category_name, sum(entry.amount) AS amount
                        FROM ledger_entries entry
                        JOIN categories category ON category.id = entry.category_id
                        WHERE entry.user_id = :userId AND entry.status = 'ACTIVE' AND entry.type = 'EXPENSE'
                          AND entry.entry_date BETWEEN :from AND :to
                        GROUP BY category.id, category.name
                        ORDER BY sum(entry.amount) DESC, category.id
                        """)
                .param("userId", userId)
                .param("from", from)
                .param("to", to)
                .query(CategoryTotal.class)
                .list();
    }

    /** The given number of months up to and including the last one, the oldest first. */
    public List<MonthTotal> monthly(Long userId, YearMonth last, int months) {
        return jdbcClient.sql("""
                        SELECT month::date AS month,
                               coalesce(sum(amount) FILTER (WHERE type = 'EXPENSE'), 0) AS expense,
                               coalesce(sum(amount) FILTER (WHERE type = 'INCOME'), 0) AS income
                        FROM generate_series(CAST(:first AS DATE), CAST(:last AS DATE), INTERVAL '1 month') month
                        LEFT JOIN ledger_entries entry
                            ON entry.entry_date >= month AND entry.entry_date < month + INTERVAL '1 month'
                                AND entry.user_id = :userId AND entry.status = 'ACTIVE'
                        GROUP BY month
                        ORDER BY month
                        """)
                .param("userId", userId)
                .param("first", last.minusMonths(months - 1L).atDay(1))
                .param("last", last.atDay(1))
                .query((row, number) -> new MonthTotal(
                        YearMonth.from(row.getObject("month", LocalDate.class)),
                        row.getLong("expense"),
                        row.getLong("income")))
                .list();
    }
}
