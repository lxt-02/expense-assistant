package com.expenseassistant.account;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Locks an email for 15 minutes after five wrong passwords in a row. */
@Repository
class LoginAttempts {

    private static final int MAX_FAILURES = 5;

    private final JdbcClient jdbcClient;

    LoginAttempts(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /** Empty when the email is not locked. */
    public Optional<Duration> remainingLock(String email) {
        return jdbcClient.sql("""
                        SELECT locked_until FROM login_attempts
                        WHERE email = :email AND locked_until > now()
                        """)
                .param("email", email)
                .query((row, number) -> row.getTimestamp("locked_until").toInstant())
                .optional()
                .map(lockedUntil -> Duration.between(Instant.now(), lockedUntil).plusSeconds(1));
    }

    @Transactional
    public void recordFailure(String email) {
        // After a lock has ended the count starts again
        jdbcClient.sql("""
                        INSERT INTO login_attempts AS attempt (email, failures) VALUES (:email, 1)
                        ON CONFLICT (email) DO UPDATE SET
                            failures = CASE WHEN attempt.locked_until <= now() THEN 1 ELSE attempt.failures + 1 END,
                            locked_until = CASE
                                WHEN attempt.locked_until > now() THEN attempt.locked_until
                                WHEN attempt.locked_until IS NULL AND attempt.failures + 1 >= :maxFailures
                                    THEN now() + INTERVAL '15 minutes'
                            END,
                            updated_at = now()
                        """)
                .param("email", email)
                .param("maxFailures", MAX_FAILURES)
                .update();
    }

    @Transactional
    public void clear(String email) {
        jdbcClient.sql("DELETE FROM login_attempts WHERE email = :email").param("email", email).update();
    }

    @Scheduled(cron = "0 15 3 * * *", zone = "Asia/Ho_Chi_Minh")
    @Transactional
    public void deleteOld() {
        jdbcClient.sql("DELETE FROM login_attempts WHERE updated_at < now() - INTERVAL '1 day'").update();
    }
}
