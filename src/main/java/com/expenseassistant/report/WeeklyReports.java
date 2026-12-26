package com.expenseassistant.report;

import com.expenseassistant.common.Money;
import com.expenseassistant.parser.Period;
import com.expenseassistant.statistics.Statistics;
import com.expenseassistant.statistics.Statistics.CategoryTotal;
import com.expenseassistant.statistics.Statistics.Filter;
import com.expenseassistant.statistics.Statistics.Summary;
import com.expenseassistant.zalo.MessageQuota;
import com.expenseassistant.zalo.OutboundMessageQueue;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Every Sunday evening, for users who switched it on (UC-07, SYS-03). */
@Component
public class WeeklyReports {

    private static final Logger log = LoggerFactory.getLogger(WeeklyReports.class);

    private record Receiver(Long userId, String chatId) {
    }

    private final JdbcClient jdbcClient;
    private final Statistics statistics;
    private final OutboundMessageQueue messageQueue;
    private final MessageQuota quota;
    private final TransactionTemplate transaction;
    private final Clock clock;

    public WeeklyReports(JdbcClient jdbcClient, Statistics statistics, OutboundMessageQueue messageQueue,
            MessageQuota quota, TransactionTemplate transaction, Clock clock) {
        this.jdbcClient = jdbcClient;
        this.statistics = statistics;
        this.messageQueue = messageQueue;
        this.quota = quota;
        this.transaction = transaction;
        this.clock = clock;
    }

    /**
     * Runs several times, so a restart at eight o'clock does not lose the reports. The database
     * accepts only one report per user and week.
     */
    @Scheduled(cron = "0 */10 20-23 * * SUN", zone = "Asia/Ho_Chi_Minh")
    public void writeReports() {
        if (!quota.allowsReports()) {
            log.warn("No weekly reports, because the remaining messages of this month are kept for replies");
            return;
        }
        Period week = Period.thisWeek(LocalDate.now(clock));
        for (Receiver receiver : receiversWithoutReport(week.from())) {
            try {
                transaction.executeWithoutResult(status -> write(receiver, week));
            } catch (RuntimeException exception) {
                log.warn("Weekly report of user {} failed: {}",
                        receiver.userId(), exception.getClass().getSimpleName());
            }
        }
    }

    private void write(Receiver receiver, Period week) {
        Long userId = receiver.userId();
        Summary total = statistics.summary(userId, new Filter(week.from(), week.to(), null, null));
        if (total.count() == 0) {
            return;
        }
        Summary before = statistics.summary(
                userId, new Filter(week.from().minusWeeks(1), week.to().minusWeeks(1), null, null));
        List<CategoryTotal> categories = statistics.expensesByCategory(userId, week.from(), week.to());
        messageQueue.addWeeklyReport(userId, week.from(), receiver.chatId(), text(total, before, categories));
    }

    static String text(Summary total, Summary before, List<CategoryTotal> categories) {
        StringBuilder text = new StringBuilder("Tổng kết tuần này: đã chi ").append(Money.format(total.expense()));
        if (total.income() > 0) {
            text.append(", thu ").append(Money.format(total.income()));
        }
        text.append('.');
        if (!categories.isEmpty()) {
            text.append("\nNhiều nhất: ").append(categories.stream()
                    .limit(3)
                    .map(category -> category.categoryName() + " " + Money.format(category.amount()))
                    .collect(Collectors.joining(", "))).append('.');
        }
        long difference = total.expense() - before.expense();
        text.append('\n').append(difference == 0
                ? "Bằng tuần trước."
                : "%s hơn tuần trước %s.".formatted(
                        difference > 0 ? "Nhiều" : "Ít", Money.format(Math.abs(difference))));
        return text.toString();
    }

    private List<Receiver> receiversWithoutReport(LocalDate week) {
        return jdbcClient.sql("""
                        SELECT link.user_id,
                               coalesce((SELECT event.chat_id FROM inbound_events event
                                         WHERE event.zalo_user_id = link.zalo_user_id
                                         ORDER BY event.id DESC LIMIT 1), link.zalo_user_id) AS chat_id
                        FROM zalo_links link
                        JOIN users ON users.id = link.user_id AND users.weekly_report
                        WHERE NOT EXISTS (SELECT 1 FROM outbound_messages message
                                          WHERE message.report_user_id = link.user_id AND message.report_week = :week)
                        ORDER BY link.user_id
                        """)
                .param("week", week)
                .query(Receiver.class)
                .list();
    }
}
