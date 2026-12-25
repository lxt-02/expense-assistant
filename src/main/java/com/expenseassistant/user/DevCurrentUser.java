package com.expenseassistant.user;

import com.expenseassistant.category.CategoryRepository;
import com.expenseassistant.category.DefaultCategories;
import com.expenseassistant.zalo.ZaloLink;
import com.expenseassistant.zalo.ZaloLinkRepository;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Stand-in for login: every request acts as one sample user. Replaced when login is built. */
@Component
@Profile("dev")
public class DevCurrentUser implements CurrentUser, SmartInitializingSingleton {

    static final String EMAIL = "dev@localhost";
    /** Messages of this simulated Zalo user go to the ledger of the sample user. */
    static final String ZALO_USER_ID = "dev-zalo";

    private final UserRepository userRepository;
    private final CategoryRepository categoryRepository;
    private final ZaloLinkRepository zaloLinkRepository;

    public DevCurrentUser(UserRepository userRepository, CategoryRepository categoryRepository,
            ZaloLinkRepository zaloLinkRepository) {
        this.userRepository = userRepository;
        this.categoryRepository = categoryRepository;
        this.zaloLinkRepository = zaloLinkRepository;
    }

    /** Runs before the web server accepts requests. */
    @Override
    @Transactional
    public void afterSingletonsInstantiated() {
        User user = userRepository.findByEmail(EMAIL)
                // Not a valid password hash, so nobody can ever log in as this user
                .orElseGet(() -> userRepository.save(new User(EMAIL, "!")));
        if (!categoryRepository.existsByUserId(user.getId())) {
            categoryRepository.saveAll(DefaultCategories.forUser(user.getId()));
        }
        if (!zaloLinkRepository.existsByUserId(user.getId())) {
            zaloLinkRepository.save(new ZaloLink(ZALO_USER_ID, user.getId()));
        }
    }

    @Override
    public Long id() {
        return userRepository.findByEmail(EMAIL).map(User::getId).orElseThrow();
    }
}
