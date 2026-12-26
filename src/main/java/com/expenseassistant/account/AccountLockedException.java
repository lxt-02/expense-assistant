package com.expenseassistant.account;

import com.expenseassistant.common.ApiException;
import java.time.Duration;
import org.springframework.http.HttpStatus;

public class AccountLockedException extends ApiException {

    private final Duration retryAfter;

    AccountLockedException(Duration retryAfter) {
        super(HttpStatus.LOCKED, "ACCOUNT_LOCKED", "Too many wrong passwords");
        this.retryAfter = retryAfter;
    }

    public Duration getRetryAfter() {
        return retryAfter;
    }
}
