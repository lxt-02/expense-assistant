package com.expenseassistant.account;

import com.expenseassistant.user.User;
import com.expenseassistant.user.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class AccountSettings {

    private final UserRepository userRepository;

    AccountSettings(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /** Null leaves a setting unchanged. */
    @Transactional
    public User change(Long userId, Boolean aiConsent, Boolean weeklyReport) {
        User user = userRepository.findById(userId).orElseThrow();
        user.changeSettings(
                aiConsent == null ? user.isAiConsent() : aiConsent,
                weeklyReport == null ? user.isWeeklyReport() : weeklyReport);
        return user;
    }
}
