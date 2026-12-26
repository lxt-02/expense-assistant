package com.expenseassistant.account;

import com.expenseassistant.common.ApiException;
import com.expenseassistant.security.SignInSessions;
import com.expenseassistant.user.User;
import com.expenseassistant.user.UserRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Erases a user with everything that belongs to them (UC-10). */
@Service
class AccountDeletion {

    /** Processed messages know their user, waiting ones only the Zalo account. */
    private static final String EVENTS_OF_USER = """
            SELECT id FROM inbound_events
            WHERE user_id = :userId
               OR zalo_user_id IN (SELECT zalo_user_id FROM zalo_links WHERE user_id = :userId)
            """;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final SignInSessions sessions;
    private final JdbcClient jdbcClient;

    AccountDeletion(UserRepository userRepository, PasswordEncoder passwordEncoder, SignInSessions sessions,
            JdbcClient jdbcClient) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.sessions = sessions;
        this.jdbcClient = jdbcClient;
    }

    @Transactional
    public void delete(Long userId, String password) {
        User user = userRepository.findById(userId).orElseThrow();
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw ApiException.badRequest("WRONG_PASSWORD", "Wrong password");
        }
        // A message that is processed right now finishes first or fails and finds no link afterwards
        jdbcClient.sql("SELECT id FROM users WHERE id = :userId FOR UPDATE")
                .param("userId", userId)
                .query(Long.class)
                .single();
        delete("DELETE FROM pending_questions WHERE user_id = :userId", userId);
        delete("DELETE FROM ledger_entries WHERE user_id = :userId", userId);
        delete("DELETE FROM outbound_messages WHERE report_user_id = :userId OR event_id IN ("
                + EVENTS_OF_USER + ")", userId);
        delete("DELETE FROM inbound_events WHERE id IN (" + EVENTS_OF_USER + ")", userId);
        // Categories, budgets, codes and the Zalo link are deleted with the user
        delete("DELETE FROM users WHERE id = :userId", userId);
        sessions.endAll(userId);
    }

    private void delete(String sql, Long userId) {
        jdbcClient.sql(sql).param("userId", userId).update();
    }
}
