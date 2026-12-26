package com.expenseassistant.account;

import com.expenseassistant.user.User;
import com.expenseassistant.zalo.ZaloLinkRepository;
import org.springframework.stereotype.Component;

@Component
class AccountResponses {

    private final ZaloLinkRepository linkRepository;

    AccountResponses(ZaloLinkRepository linkRepository) {
        this.linkRepository = linkRepository;
    }

    AccountResponse of(User user) {
        return new AccountResponse(user.getId(), user.getEmail(), user.getRole(), user.isAiConsent(),
                user.isWeeklyReport(), linkRepository.existsByUserId(user.getId()));
    }
}
