package com.expenseassistant.zalo;

import java.time.Duration;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Messages to send to Zalo users. */
@Repository
@Transactional(propagation = Propagation.MANDATORY)
public class OutboundMessageQueue {

    private final JdbcClient jdbcClient;

    public OutboundMessageQueue(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public void addReply(InboundEvent event, String text) {
        jdbcClient.sql("""
                        INSERT INTO outbound_messages (event_id, trace_id, chat_id, text)
                        VALUES (:eventId, :traceId, :chatId, :text)
                        """)
                .param("eventId", event.id())
                .param("traceId", event.traceId())
                .param("chatId", event.chatId())
                .param("text", text)
                .update();
    }

    /** Does nothing if the user already has a report for this week. */
    public void addWeeklyReport(Long userId, LocalDate week, String chatId, String text) {
        jdbcClient.sql("""
                        INSERT INTO outbound_messages (report_user_id, report_week, chat_id, text)
                        VALUES (:userId, :week, :chatId, :text)
                        ON CONFLICT (report_user_id, report_week) DO NOTHING
                        """)
                .param("userId", userId)
                .param("week", week)
                .param("chatId", chatId)
                .param("text", text)
                .update();
    }

    /**
     * Locks the next message until the transaction ends, so no other worker sends it too.
     * Messages of one chat are sent in order.
     */
    public Optional<OutboundMessage> lockNext() {
        return jdbcClient.sql("""
                        SELECT message.id, message.trace_id, message.chat_id, message.text,
                               message.report_user_id IS NOT NULL AS report, message.attempts + 1 AS attempt
                        FROM outbound_messages message
                        WHERE message.status = 'PENDING'
                          AND message.next_attempt_at <= now()
                          AND NOT EXISTS (
                                SELECT 1
                                FROM outbound_messages earlier
                                WHERE earlier.chat_id = message.chat_id
                                  AND earlier.id < message.id
                                  AND earlier.status = 'PENDING')
                        ORDER BY message.id
                        LIMIT 1
                        FOR UPDATE SKIP LOCKED
                        """)
                .query(OutboundMessage.class)
                .optional();
    }

    public void markSent(OutboundMessage message) {
        jdbcClient.sql("""
                        UPDATE outbound_messages SET status = 'SENT', attempts = :attempt, sent_at = now()
                        WHERE id = :id
                        """)
                .param("attempt", message.attempt())
                .param("id", message.id())
                .update();
    }

    public void markFailed(OutboundMessage message) {
        jdbcClient.sql("UPDATE outbound_messages SET status = 'FAILED', attempts = :attempt WHERE id = :id")
                .param("attempt", message.attempt())
                .param("id", message.id())
                .update();
    }

    /** The user can see the result on the web instead. */
    public void markSkipped(OutboundMessage message) {
        jdbcClient.sql("UPDATE outbound_messages SET status = 'SKIPPED' WHERE id = :id")
                .param("id", message.id())
                .update();
    }

    public void retryAfter(OutboundMessage message, Duration delay) {
        jdbcClient.sql("""
                        UPDATE outbound_messages
                        SET attempts = :attempt, next_attempt_at = now() + make_interval(secs => :seconds)
                        WHERE id = :id
                        """)
                .param("attempt", message.attempt())
                .param("seconds", delay.toSeconds())
                .param("id", message.id())
                .update();
    }
}
