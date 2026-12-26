package com.expenseassistant;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

import com.expenseassistant.category.CategoryRepository;
import com.expenseassistant.category.DefaultCategories;
import com.expenseassistant.security.SignedInUser;
import com.expenseassistant.user.Role;
import com.expenseassistant.user.User;
import com.expenseassistant.user.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Creates users for tests and signs requests in as them. */
@TestComponent
public class SignedIn {

    private final UserRepository userRepository;
    private final CategoryRepository categoryRepository;

    public SignedIn(UserRepository userRepository, CategoryRepository categoryRepository) {
        this.userRepository = userRepository;
        this.categoryRepository = categoryRepository;
    }

    public Long newUser() {
        User user = new User(UUID.randomUUID() + "@example.com", "!");
        user.verifyEmail("!", Instant.now());
        Long userId = userRepository.saveAndFlush(user).getId();
        categoryRepository.saveAllAndFlush(DefaultCategories.forUser(userId));
        return userId;
    }

    public static RequestPostProcessor as(Long userId) {
        return as(userId, Role.USER);
    }

    public static RequestPostProcessor as(Long userId, Role role) {
        var token = UsernamePasswordAuthenticationToken.authenticated(new SignedInUser(userId, role), null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role)));
        return request -> csrf().postProcessRequest(authentication(token).postProcessRequest(request));
    }
}
