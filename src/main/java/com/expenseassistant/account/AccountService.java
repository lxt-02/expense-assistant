package com.expenseassistant.account;

import com.expenseassistant.account.AccountTokens.Purpose;
import com.expenseassistant.category.CategoryRepository;
import com.expenseassistant.category.DefaultCategories;
import com.expenseassistant.common.ApiException;
import com.expenseassistant.common.AppProperties;
import com.expenseassistant.security.SignInSessions;
import com.expenseassistant.user.User;
import com.expenseassistant.user.UserRepository;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Registration, login and password reset (UC-01). */
@Service
public class AccountService {

    private final UserRepository userRepository;
    private final CategoryRepository categoryRepository;
    private final AccountTokens accountTokens;
    private final LoginAttempts loginAttempts;
    private final SignInSessions sessions;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher events;
    private final AppProperties properties;
    private final JdbcClient jdbcClient;
    /** Compared when the email is unknown, so the answer takes as long as for a known one. */
    private final String unknownUserHash;

    public AccountService(UserRepository userRepository, CategoryRepository categoryRepository,
            AccountTokens accountTokens, LoginAttempts loginAttempts, SignInSessions sessions,
            PasswordEncoder passwordEncoder, ApplicationEventPublisher events, AppProperties properties,
            JdbcClient jdbcClient) {
        this.userRepository = userRepository;
        this.categoryRepository = categoryRepository;
        this.accountTokens = accountTokens;
        this.loginAttempts = loginAttempts;
        this.sessions = sessions;
        this.passwordEncoder = passwordEncoder;
        this.events = events;
        this.properties = properties;
        this.jdbcClient = jdbcClient;
        this.unknownUserHash = passwordEncoder.encode("unknown user");
    }

    /** The caller cannot see whether the email was already registered; only its owner gets to know. */
    @Transactional
    public void register(String email, String password) {
        String normalizedEmail = normalize(email);
        String passwordHash = passwordEncoder.encode(password);
        // Two registrations of one email at the same time must not fail with an error
        jdbcClient.sql("""
                        INSERT INTO users (email, password_hash) VALUES (:email, :passwordHash)
                        ON CONFLICT (lower(email)) DO NOTHING
                        """)
                .param("email", normalizedEmail)
                .param("passwordHash", passwordHash)
                .update();
        User user = userRepository.findByEmailIgnoreCase(normalizedEmail).orElseThrow();
        if (user.isEmailVerified()) {
            events.publishEvent(new Mail(user.getEmail(), "Bạn đã có tài khoản Trợ lý chi tiêu", """
                    Có người vừa đăng ký bằng email này, nhưng bạn đã có tài khoản rồi.
                    Bạn đăng nhập tại %s, hoặc chọn Quên mật khẩu nếu không nhớ.
                    Nếu không phải bạn, hãy bỏ qua email này.
                    """.formatted(properties.webUrl())));
            return;
        }
        String token = accountTokens.create(user.getId(), Purpose.VERIFY_EMAIL, passwordHash);
        events.publishEvent(new Mail(user.getEmail(), "Xác minh email cho Trợ lý chi tiêu", """
                Bạn mở link này trong 24 giờ để xác minh email và bắt đầu dùng:
                %s/verify-email?token=%s

                Nếu bạn không đăng ký, hãy bỏ qua email này.
                """.formatted(properties.webUrl(), token)));
    }

    @Transactional
    public void verifyEmail(String token) {
        var used = accountTokens.use(token, Purpose.VERIFY_EMAIL).orElseThrow(AccountService::invalidToken);
        User user = userRepository.findById(used.userId()).orElseThrow();
        user.verifyEmail(used.passwordHash(), Instant.now());
        if (user.getEmail().equalsIgnoreCase(properties.adminEmail())) {
            user.makeAdmin();
        }
        if (!categoryRepository.existsByUserId(user.getId())) {
            categoryRepository.saveAll(DefaultCategories.forUser(user.getId()));
        }
    }

    /** Not transactional: a failed attempt must be stored although this method throws. */
    public User checkLogin(String email, String password) {
        String normalizedEmail = normalize(email);
        loginAttempts.remainingLock(normalizedEmail).ifPresent(remaining -> {
            throw new AccountLockedException(remaining);
        });
        Optional<User> user = userRepository.findByEmailIgnoreCase(normalizedEmail);
        boolean matches = passwordEncoder.matches(password, user.map(User::getPasswordHash).orElse(unknownUserHash));
        if (user.isEmpty() || !matches) {
            loginAttempts.recordFailure(normalizedEmail);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "BAD_CREDENTIALS", "Wrong email or password");
        }
        if (!user.get().isEmailVerified()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "EMAIL_NOT_VERIFIED", "Email is not verified");
        }
        loginAttempts.clear(normalizedEmail);
        return user.get();
    }

    @Transactional
    public void requestPasswordReset(String email) {
        userRepository.findByEmailIgnoreCase(normalize(email)).filter(User::isEmailVerified).ifPresent(user -> {
            String token = accountTokens.create(user.getId(), Purpose.RESET_PASSWORD, null);
            events.publishEvent(new Mail(user.getEmail(), "Đặt lại mật khẩu Trợ lý chi tiêu", """
                    Bạn mở link này trong 30 phút để đặt mật khẩu mới. Link chỉ dùng được một lần:
                    %s/reset-password?token=%s

                    Nếu bạn không yêu cầu, hãy bỏ qua email này, mật khẩu cũ vẫn dùng được.
                    """.formatted(properties.webUrl(), token)));
        });
    }

    @Transactional
    public void resetPassword(String token, String password) {
        var used = accountTokens.use(token, Purpose.RESET_PASSWORD).orElseThrow(AccountService::invalidToken);
        User user = userRepository.findById(used.userId()).orElseThrow();
        user.changePassword(passwordEncoder.encode(password));
        loginAttempts.clear(normalize(user.getEmail()));
        sessions.endAll(user.getId());
    }

    private static String normalize(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    private static ApiException invalidToken() {
        return ApiException.badRequest("TOKEN_INVALID", "The link is invalid, used or expired");
    }
}
