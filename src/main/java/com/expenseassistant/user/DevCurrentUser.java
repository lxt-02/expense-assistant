package com.expenseassistant.user;

import com.expenseassistant.category.CategoryRepository;
import com.expenseassistant.category.DefaultCategories;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Stand-in for login: every request acts as one sample user. Replaced when login is built. */
@Component
@Profile("dev")
public class DevCurrentUser implements CurrentUser, SmartInitializingSingleton {

    static final String EMAIL = "dev@localhost";

    private final UserRepository userRepository;
    private final CategoryRepository categoryRepository;

    public DevCurrentUser(UserRepository userRepository, CategoryRepository categoryRepository) {
        this.userRepository = userRepository;
        this.categoryRepository = categoryRepository;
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
    }

    @Override
    public Long id() {
        return userRepository.findByEmail(EMAIL).map(User::getId).orElseThrow();
    }
}
