package com.expenseassistant.ai;

import com.expenseassistant.ai.LanguageModel.Answer;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Clock;
import java.time.LocalDate;
import java.util.OptionalLong;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Records every call and enforces the daily limits (AI-07, BR-13). */
@Repository
public class AiCallLog {

    public static final int DAILY_LIMIT = 400;
    static final int DAILY_LIMIT_PER_USER = 30;

    enum Outcome {
        OK,
        BAD_JSON,
        ERROR
    }

    private final JdbcClient jdbcClient;
    private final Clock clock;

    AiCallLog(JdbcClient jdbcClient, Clock clock) {
        this.jdbcClient = jdbcClient;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public int callsToday() {
        return count(null);
    }

    /** Empty when a limit of today is reached. A failed call counts too. {@code userId} may be null. */
    @Transactional
    public OptionalLong start(Long userId, String model, String promptVersion) {
        // Calls that start at the same time must not pass the limit together
        jdbcClient.sql("SELECT pg_advisory_xact_lock(hashtextextended('ai_calls', 0))")
                .query((row, number) -> number)
                .single();
        if (count(null) >= DAILY_LIMIT || userId != null && count(userId) >= DAILY_LIMIT_PER_USER) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(jdbcClient.sql("""
                        INSERT INTO ai_calls (user_id, model, prompt_version) VALUES (:userId, :model, :version)
                        RETURNING id
                        """)
                .param("userId", userId, Types.BIGINT)
                .param("model", model)
                .param("version", promptVersion)
                .query(Long.class)
                .single());
    }

    /** {@code answer} is null after an error. */
    @Transactional
    public void finish(long callId, Outcome outcome, long latencyMillis, Answer answer) {
        jdbcClient.sql("""
                        UPDATE ai_calls SET outcome = :outcome, latency_ms = :latency,
                                            input_tokens = :input, output_tokens = :output
                        WHERE id = :id
                        """)
                .param("outcome", outcome.name())
                .param("latency", latencyMillis)
                .param("input", answer == null ? null : answer.inputTokens(), Types.INTEGER)
                .param("output", answer == null ? null : answer.outputTokens(), Types.INTEGER)
                .param("id", callId)
                .update();
    }

    private int count(Long userId) {
        return jdbcClient.sql("""
                        SELECT count(*) FROM ai_calls
                        WHERE called_at >= :midnight AND (CAST(:userId AS BIGINT) IS NULL OR user_id = :userId)
                        """)
                .param("midnight", Timestamp.from(LocalDate.now(clock).atStartOfDay(clock.getZone()).toInstant()))
                .param("userId", userId, Types.BIGINT)
                .query(Integer.class)
                .single();
    }
}
