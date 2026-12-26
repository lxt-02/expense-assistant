package com.expenseassistant.dev;

import com.expenseassistant.category.CategoryRepository;
import com.expenseassistant.category.DefaultCategories;
import com.expenseassistant.user.User;
import com.expenseassistant.user.UserRepository;
import com.expenseassistant.zalo.ZaloLink;
import com.expenseassistant.zalo.ZaloLinkRepository;
import java.time.Instant;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Two accounts with a known password for a developer computer. */
@Component
@Profile("dev")
public class DevData implements SmartInitializingSingleton {

    private static final String PASSWORD = "dev-password";
    private static final String USER_EMAIL = "dev@localhost";
    private static final String ADMIN_EMAIL = "admin@localhost";
    /** Messages of this simulated Zalo user go to the ledger of the first account. */
    private static final String ZALO_USER_ID = "dev-zalo";

    private final UserRepository userRepository;
    private final CategoryRepository categoryRepository;
    private final ZaloLinkRepository zaloLinkRepository;
    private final PasswordEncoder passwordEncoder;

    public DevData(UserRepository userRepository, CategoryRepository categoryRepository,
            ZaloLinkRepository zaloLinkRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.categoryRepository = categoryRepository;
        this.zaloLinkRepository = zaloLinkRepository;
        this.passwordEncoder = passwordEncoder;
    }

    /** Runs before the web server accepts requests. */
    @Override
    @Transactional
    public void afterSingletonsInstantiated() {
        boolean firstStart = userRepository.findByEmailIgnoreCase(USER_EMAIL)
                .filter(User::isEmailVerified).isEmpty();
        User user = createIfMissing(USER_EMAIL);
        createIfMissing(ADMIN_EMAIL).makeAdmin();
        // Not again later, so unlinking can be tried out
        if (firstStart && !zaloLinkRepository.existsByUserId(user.getId())) {
            zaloLinkRepository.save(new ZaloLink(ZALO_USER_ID, user.getId()));
        }
    }

    private User createIfMissing(String email) {
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseGet(() -> userRepository.save(new User(email, "!")));
        if (!user.isEmailVerified()) {
            user.verifyEmail(passwordEncoder.encode(PASSWORD), Instant.now());
        }
        if (!categoryRepository.existsByUserId(user.getId())) {
            categoryRepository.saveAll(DefaultCategories.forUser(user.getId()));
        }
        return user;
    }
}
