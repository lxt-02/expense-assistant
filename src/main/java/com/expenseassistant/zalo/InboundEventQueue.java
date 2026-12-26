package com.expenseassistant.zalo;

import java.sql.Timestamp;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Stores received messages and hands them out in order, one at a time per sender (BR-03, BR-04). */
@Repository
public class InboundEventQueue {

    private final JdbcClient jdbcClient;

    public InboundEventQueue(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /** Returns the id of the new event, or empty if this message was stored before. */
    @Transactional
    public Optional<Long> add(IncomingMessage message) {
        // Without this lock two messages of one sender could become visible in the wrong order
        jdbcClient.sql("SELECT pg_advisory_xact_lock(hashtextextended(:zaloUserId, 0))")
                .param("zaloUserId", message.zaloUserId())
                .query((row, number) -> number)
                .single();
        return jdbcClient.sql("""
                        INSERT INTO inbound_events (event_key, zalo_user_id, chat_id, content, sent_at)
                        VALUES (:eventKey, :zaloUserId, :chatId, :content, :sentAt)
                        ON CONFLICT (event_key) DO NOTHING
                        RETURNING id
                        """)
                .param("eventKey", message.eventKey())
                .param("zaloUserId", message.zaloUserId())
                .param("chatId", message.chatId())
                .param("content", message.text())
                .param("sentAt", Timestamp.from(message.sentAt()))
                .query(Long.class)
                .optional();
    }

    /**
     * Takes the next event that may run now. A later message of a sender waits until the earlier
     * ones are done or failed. An event whose worker stopped is taken again after two minutes.
     */
    @Transactional
    public Optional<InboundEvent> claimNext() {
        return jdbcClient.sql("""
                        UPDATE inbound_events
                        SET status = 'PROCESSING', attempts = attempts + 1, claimed_at = now()
                        WHERE id = (
                            SELECT event.id
                            FROM inbound_events event
                            WHERE (event.status = 'RECEIVED'
                                    OR event.status = 'RETRY' AND event.next_attempt_at <= now()
                                    OR event.status = 'PROCESSING'
                                        AND event.claimed_at < now() - INTERVAL '2 minutes')
                              AND NOT EXISTS (
                                    SELECT 1
                                    FROM inbound_events earlier
                                    WHERE earlier.zalo_user_id = event.zalo_user_id
                                      AND earlier.id < event.id
                                      AND earlier.status NOT IN ('DONE', 'FAILED'))
                            ORDER BY event.id
                            LIMIT 1
                            FOR UPDATE SKIP LOCKED)
                        RETURNING id, trace_id, zalo_user_id, chat_id, content, sent_at, attempts
                        """)
                .query((row, number) -> new InboundEvent(
                        row.getLong("id"),
                        row.getObject("trace_id", UUID.class),
                        row.getString("zalo_user_id"),
                        row.getString("chat_id"),
                        row.getString("content"),
                        row.getTimestamp("sent_at").toInstant(),
                        row.getInt("attempts")))
                .optional();
    }

    @Transactional
    public void assignUser(InboundEvent event, Long userId) {
        jdbcClient.sql("UPDATE inbound_events SET user_id = :userId WHERE id = :id")
                .param("userId", userId)
                .param("id", event.id())
                .update();
    }

    /** Returns false if another worker has taken the event over; then nothing may be saved. */
    @Transactional
    public boolean markDone(InboundEvent event) {
        return finish(event, "DONE", null);
    }

    @Transactional
    public boolean markFailed(InboundEvent event, String errorType) {
        return finish(event, "FAILED", errorType);
    }

    @Transactional
    public boolean retryAfter(InboundEvent event, Duration delay, String errorType) {
        return jdbcClient.sql("""
                        UPDATE inbound_events
                        SET status = 'RETRY', error_type = :errorType,
                            next_attempt_at = now() + make_interval(secs => :seconds)
                        WHERE id = :id AND status = 'PROCESSING' AND attempts = :attempt
                        """)
                .param("errorType", errorType)
                .param("seconds", delay.toSeconds())
                .param("id", event.id())
                .param("attempt", event.attempt())
                .update() == 1;
    }

    public enum RetryResult {
        STARTED,
        NOT_FAILED,
        NOT_FOUND
    }

    /** Gives a failed event all its attempts again. An erased message cannot be processed any more. */
    @Transactional
    public RetryResult retryFailed(long eventId) {
        int started = jdbcClient.sql("""
                        UPDATE inbound_events
                        SET status = 'RETRY', attempts = 0, next_attempt_at = now(), finished_at = NULL
                        WHERE id = :id AND status = 'FAILED' AND content IS NOT NULL
                        """)
                .param("id", eventId)
                .update();
        if (started == 1) {
            return RetryResult.STARTED;
        }
        boolean exists = jdbcClient.sql("SELECT EXISTS (SELECT 1 FROM inbound_events WHERE id = :id)")
                .param("id", eventId)
                .query(Boolean.class)
                .single();
        return exists ? RetryResult.NOT_FAILED : RetryResult.NOT_FOUND;
    }

    /** The text of a message is only kept for 30 days (BR-15, SYS-05). */
    @Scheduled(cron = "0 0 3 * * *", zone = "Asia/Ho_Chi_Minh")
    @Transactional
    public void eraseOldContent() {
        jdbcClient.sql("""
                        UPDATE inbound_events SET content = NULL
                        WHERE content IS NOT NULL AND received_at < now() - INTERVAL '30 days'
                          AND status IN ('DONE', 'FAILED')
                        """).update();
    }

    private boolean finish(InboundEvent event, String status, String errorType) {
        return jdbcClient.sql("""
                        UPDATE inbound_events
                        SET status = :status, error_type = :errorType, finished_at = now()
                        WHERE id = :id AND status = 'PROCESSING' AND attempts = :attempt
                        """)
                .param("status", status)
                .param("errorType", errorType)
                .param("id", event.id())
                .param("attempt", event.attempt())
                .update() == 1;
    }
}
