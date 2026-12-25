package com.expenseassistant.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expenseassistant.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class UserRepositoryTests {

    @Autowired
    private UserRepository userRepository;

    @Test
    void savesUserWithDefaults() {
        User saved = userRepository.saveAndFlush(new User("a@example.com", "hash"));

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getRole()).isEqualTo(Role.USER);
        assertThat(saved.isAiConsent()).isFalse();
        assertThat(saved.isWeeklyReport()).isFalse();
    }

    @Test
    void rejectsSameEmailInDifferentCase() {
        userRepository.saveAndFlush(new User("a@example.com", "hash"));

        assertThatThrownBy(() -> userRepository.saveAndFlush(new User("A@Example.com", "hash")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
