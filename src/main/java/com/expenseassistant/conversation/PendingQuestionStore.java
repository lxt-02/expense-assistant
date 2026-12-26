package com.expenseassistant.conversation;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** At most one open question per user, valid for ten minutes (BR-05). */
@Repository
class PendingQuestionStore {

    private static final Duration VALID_FOR = Duration.ofMinutes(10);

    private final JdbcClient jdbcClient;
    private final JsonMapper jsonMapper;

    PendingQuestionStore(JdbcClient jdbcClient, JsonMapper jsonMapper) {
        this.jdbcClient = jdbcClient;
        this.jsonMapper = jsonMapper;
    }

    /** Replaces an earlier question of the same user. */
    @Transactional
    public void save(Long userId, PendingQuestion question, Instant askedAt) {
        jdbcClient.sql("DELETE FROM pending_questions WHERE user_id = :userId").param("userId", userId).update();
        jdbcClient.sql("""
                        INSERT INTO pending_questions (user_id, kind, message_date, text_before, text_after,
                                                       amount, event_id, line_no, entries, expires_at)
                        VALUES (:userId, :kind, :messageDate, :textBefore, :textAfter,
                                :amount, :eventId, :lineNo, CAST(:entries AS JSONB), :expiresAt)
                        """)
                .param("userId", userId)
                .param("kind", question.kind().name())
                .param("messageDate", question.messageDate())
                .param("textBefore", question.textBefore())
                .param("textAfter", question.textAfter())
                .param("amount", question.amount())
                .param("eventId", question.eventId())
                .param("lineNo", question.lineNo())
                .param("entries", question.entries() == null
                        ? null : jsonMapper.writeValueAsString(question.entries()))
                .param("expiresAt", Timestamp.from(askedAt.plus(VALID_FOR)))
                .update();
    }

    /** Removes and returns the open question; empty if there is none or it expired before the answer was sent. */
    @Transactional
    public Optional<PendingQuestion> take(Long userId, Instant answeredAt) {
        record Row(PendingQuestion question, Instant expiresAt) {
        }
        return jdbcClient.sql("DELETE FROM pending_questions WHERE user_id = :userId RETURNING *")
                .param("userId", userId)
                .query((row, number) -> new Row(
                        new PendingQuestion(
                                PendingQuestion.Kind.valueOf(row.getString("kind")),
                                row.getObject("message_date", LocalDate.class),
                                row.getString("text_before"),
                                row.getString("text_after"),
                                row.getObject("amount", Long.class),
                                row.getObject("event_id", Long.class),
                                row.getObject("line_no", Integer.class),
                                entries(row.getString("entries"))),
                        row.getTimestamp("expires_at").toInstant()))
                .optional()
                .filter(row -> answeredAt.isBefore(row.expiresAt()))
                .map(Row::question);
    }

    private List<PendingQuestion.Entry> entries(String json) {
        return json == null ? null : List.of(jsonMapper.readValue(json, PendingQuestion.Entry[].class));
    }

    /**
     * Questions contain message text, so expired ones are removed even if nobody answers (SYS-04).
     * The extra minutes keep a question for an answer that was sent in time but is still queued.
     */
    @Scheduled(fixedRate = 60_000)
    @Transactional
    public void deleteExpired() {
        jdbcClient.sql("DELETE FROM pending_questions WHERE expires_at < now() - INTERVAL '10 minutes'").update();
    }
}
