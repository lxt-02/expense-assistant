package com.expenseassistant.zalo;

import java.time.Instant;
import java.util.UUID;

/** A stored message that a worker has claimed. {@code attempt} counts from 1. */
public record InboundEvent(
        long id, UUID traceId, String zaloUserId, String chatId, String content, Instant sentAt, int attempt) {
}
