package com.expenseassistant.account;

import com.expenseassistant.user.Role;

public record AccountResponse(
        Long id, String email, Role role, boolean aiConsent, boolean weeklyReport, boolean zaloLinked) {
}
