package com.expenseassistant.zalo;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/** Waiting times before each new attempt: three retries, then give up. */
final class RetryPolicy {

    private static final List<Duration> DELAYS =
            List.of(Duration.ofSeconds(10), Duration.ofMinutes(1), Duration.ofMinutes(5));

    private RetryPolicy() {
    }

    /** Empty when the given attempt, counted from 1, was the last one. */
    static Optional<Duration> delayAfter(int attempt) {
        return attempt <= DELAYS.size() ? Optional.of(DELAYS.get(attempt - 1)) : Optional.empty();
    }
}
