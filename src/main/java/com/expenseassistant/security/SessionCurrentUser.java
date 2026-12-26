package com.expenseassistant.security;

import com.expenseassistant.user.CurrentUser;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
class SessionCurrentUser implements CurrentUser {

    @Override
    public Long id() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof SignedInUser user) {
            return user.id();
        }
        throw new IllegalStateException("No user is signed in");
    }
}
