package com.expenseassistant.admin;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** The state of the queues (UC-11). Never returns message text, amounts or Zalo ids. */
@Repository
@Transactional(readOnly = true)
class AdminQueries {

    record FailedEvent(
            long id, UUID traceId, Instant receivedAt, Instant finishedAt, int attempts, String errorType) {
    }

    private final JdbcClient jdbcClient;

    AdminQueries(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    long countWaitingEvents() {
        return count("SELECT count(*) FROM inbound_events WHERE status IN ('RECEIVED', 'PROCESSING', 'RETRY')");
    }

    long countFailedEvents() {
        return count("SELECT count(*) FROM inbound_events WHERE status = 'FAILED'");
    }

    long countFailedMessages() {
        return count("SELECT count(*) FROM outbound_messages WHERE status = 'FAILED'");
    }

    Page<FailedEvent> failedEvents(Pageable pageable) {
        List<FailedEvent> events = jdbcClient.sql("""
                        SELECT id, trace_id, received_at, finished_at, attempts, error_type
                        FROM inbound_events WHERE status = 'FAILED'
                        ORDER BY id DESC LIMIT :limit OFFSET :offset
                        """)
                .param("limit", pageable.getPageSize())
                .param("offset", pageable.getOffset())
                .query(FailedEvent.class)
                .list();
        return new PageImpl<>(events, pageable, countFailedEvents());
    }

    private long count(String sql) {
        return jdbcClient.sql(sql).query(Long.class).single();
    }
}
