package com.expenseassistant.link;

import com.expenseassistant.common.SecretTokens;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Six-character codes that connect a Zalo account, and the count of wrong ones. */
@Repository
class LinkCodes {

    /** Without 0, O, 1, I and L, which look alike. */
    private static final String LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ";
    private static final String DIGITS = "23456789";
    private static final int LENGTH = 6;
    /** A code always contains a digit, so a six-letter word is not taken for one. */
    private static final Pattern FORMAT = Pattern.compile("(?=.*\\d)[A-Z0-9]{" + LENGTH + "}");
    private static final int MAX_FAILURES = 5;

    record NewCode(String code, Instant expiresAt) {
    }

    private final JdbcClient jdbcClient;

    LinkCodes(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    static boolean hasCodeFormat(String text) {
        return FORMAT.matcher(normalize(text)).matches();
    }

    /** Replaces the earlier code of the user. */
    @Transactional
    public NewCode create(Long userId) {
        String code;
        do {
            code = SecretTokens.randomCode(LETTERS + DIGITS, LENGTH);
        } while (!hasCodeFormat(code));
        Instant expiresAt = jdbcClient.sql("""
                        INSERT INTO link_codes (user_id, code_hash, expires_at)
                        VALUES (:userId, :hash, now() + INTERVAL '10 minutes')
                        ON CONFLICT (user_id) DO UPDATE
                            SET code_hash = excluded.code_hash, expires_at = excluded.expires_at
                        RETURNING expires_at
                        """)
                .param("userId", userId)
                .param("hash", SecretTokens.hash(code))
                .query((row, number) -> row.getTimestamp("expires_at").toInstant())
                .single();
        return new NewCode(code, expiresAt);
    }

    public boolean isOpen(String code) {
        return jdbcClient.sql(
                        "SELECT EXISTS (SELECT 1 FROM link_codes WHERE code_hash = :hash AND expires_at > now())")
                .param("hash", SecretTokens.hash(normalize(code)))
                .query(Boolean.class)
                .single();
    }

    /** Deletes the code and returns its user, so of two senders only the first one succeeds. */
    @Transactional
    public Optional<Long> use(String code) {
        return jdbcClient.sql(
                        "DELETE FROM link_codes WHERE code_hash = :hash AND expires_at > now() RETURNING user_id")
                .param("hash", SecretTokens.hash(normalize(code)))
                .query(Long.class)
                .optional();
    }

    public boolean isBlocked(String zaloUserId) {
        return jdbcClient.sql("""
                        SELECT EXISTS (SELECT 1 FROM link_attempts
                                       WHERE zalo_user_id = :zaloUserId AND blocked_until > now())
                        """)
                .param("zaloUserId", zaloUserId)
                .query(Boolean.class)
                .single();
    }

    /** The fifth wrong code blocks the Zalo account for 15 minutes. */
    @Transactional
    public void recordFailure(String zaloUserId) {
        jdbcClient.sql("""
                        INSERT INTO link_attempts AS attempt (zalo_user_id, failures) VALUES (:zaloUserId, 1)
                        ON CONFLICT (zalo_user_id) DO UPDATE SET
                            failures = CASE WHEN attempt.blocked_until <= now() THEN 1 ELSE attempt.failures + 1 END,
                            blocked_until = CASE
                                WHEN attempt.blocked_until IS NULL AND attempt.failures + 1 >= :maxFailures
                                    THEN now() + INTERVAL '15 minutes'
                            END,
                            updated_at = now()
                        """)
                .param("zaloUserId", zaloUserId)
                .param("maxFailures", MAX_FAILURES)
                .update();
    }

    @Transactional
    public void clearFailures(String zaloUserId) {
        jdbcClient.sql("DELETE FROM link_attempts WHERE zalo_user_id = :zaloUserId")
                .param("zaloUserId", zaloUserId)
                .update();
    }

    @Scheduled(cron = "0 20 3 * * *", zone = "Asia/Ho_Chi_Minh")
    @Transactional
    public void deleteOld() {
        jdbcClient.sql("DELETE FROM link_codes WHERE expires_at < now()").update();
        jdbcClient.sql("DELETE FROM link_attempts WHERE updated_at < now() - INTERVAL '1 day'").update();
    }

    private static String normalize(String code) {
        return code.strip().toUpperCase(Locale.ROOT);
    }
}
