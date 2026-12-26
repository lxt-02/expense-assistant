package com.expenseassistant.zalo;

import java.time.Clock;
import java.time.YearMonth;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Counts the messages of a month, because Zalo only allows a fixed number (BR-12). */
@Component
@Transactional
public class MessageQuota {

    public static final int MONTHLY_LIMIT = 3_000;
    /** From here on, the rest of the month is only for replies. */
    public static final int REPORT_LIMIT = 2_700;

    private final JdbcClient jdbcClient;
    private final Clock clock;

    public MessageQuota(JdbcClient jdbcClient, Clock clock) {
        this.jdbcClient = jdbcClient;
        this.clock = clock;
    }

    public boolean allowsReplies() {
        return sentThisMonth() < MONTHLY_LIMIT;
    }

    public boolean allowsReports() {
        return sentThisMonth() < REPORT_LIMIT;
    }

    @Transactional(readOnly = true)
    public int sentThisMonth() {
        return jdbcClient.sql("SELECT sent FROM monthly_quota WHERE month = :month")
                .param("month", YearMonth.now(clock).atDay(1))
                .query(Integer.class)
                .optional()
                .orElse(0);
    }

    void countSent() {
        jdbcClient.sql("""
                        INSERT INTO monthly_quota AS quota (month, sent) VALUES (:month, 1)
                        ON CONFLICT (month) DO UPDATE SET sent = quota.sent + 1
                        """)
                .param("month", YearMonth.now(clock).atDay(1))
                .update();
    }
}
