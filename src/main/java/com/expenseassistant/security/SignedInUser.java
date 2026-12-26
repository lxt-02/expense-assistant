package com.expenseassistant.security;

import com.expenseassistant.user.Role;
import java.io.Serializable;
import java.security.Principal;

/** Who a session belongs to. Sessions of a user are found by this name. */
public record SignedInUser(Long id, Role role) implements Principal, Serializable {

    @Override
    public String getName() {
        return id.toString();
    }
}
