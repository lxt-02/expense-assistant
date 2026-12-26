package com.expenseassistant.account;

import com.expenseassistant.common.SecretTokens;
import java.time.Duration;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** One-time links for emails. */
@Repository
class AccountTokens {

    enum Purpose {
        VERIFY_EMAIL(Duration.ofHours(24)),
        RESET_PASSWORD(Duration.ofMinutes(30));

        private final Duration validFor;

        Purpose(Duration validFor) {
            this.validFor = validFor;
        }
    }

    /** {@code passwordHash} is null for a password reset. */
    record UsedToken(Long userId, String passwordHash) {
    }

    private final JdbcClient jdbcClient;

    AccountTokens(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /** Returns the secret for the link; only its hash is stored. */
    @Transactional
    public String create(Long userId, Purpose purpose, String passwordHash) {
        String token = SecretTokens.randomToken();
        jdbcClient.sql("""
                        INSERT INTO account_tokens (user_id, purpose, token_hash, password_hash, expires_at)
                        VALUES (:userId, :purpose, :hash, :passwordHash, now() + make_interval(secs => :seconds))
                        """)
                .param("userId", userId)
                .param("purpose", purpose.name())
                .param("hash", SecretTokens.hash(token))
                .param("passwordHash", passwordHash)
                .param("seconds", purpose.validFor.toSeconds())
                .update();
        return token;
    }

    /** Works once: the token and all others of the user for this purpose are deleted. */
    @Transactional
    public Optional<UsedToken> use(String token, Purpose purpose) {
        Optional<UsedToken> used = jdbcClient.sql("""
                        DELETE FROM account_tokens
                        WHERE token_hash = :hash AND purpose = :purpose AND expires_at > now()
                        RETURNING user_id, password_hash
                        """)
                .param("hash", SecretTokens.hash(token))
                .param("purpose", purpose.name())
                .query(UsedToken.class)
                .optional();
        used.ifPresent(found -> jdbcClient.sql(
                        "DELETE FROM account_tokens WHERE user_id = :userId AND purpose = :purpose")
                .param("userId", found.userId())
                .param("purpose", purpose.name())
                .update());
        return used;
    }

    @Scheduled(cron = "0 15 3 * * *", zone = "Asia/Ho_Chi_Minh")
    @Transactional
    public void deleteExpired() {
        jdbcClient.sql("DELETE FROM account_tokens WHERE expires_at < now()").update();
    }
}
