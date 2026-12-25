package com.expenseassistant.zalo;

import java.time.Instant;

/** A text message as Zalo reports it. */
public record IncomingMessage(String messageId, String zaloUserId, String chatId, String text, Instant sentAt) {

    /** The same message always has the same key, however often it is delivered. */
    String eventKey() {
        return zaloUserId + ":" + messageId;
    }
}
