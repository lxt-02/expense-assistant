package com.expenseassistant.zalo;

import java.util.UUID;

/** A message waiting to be sent. {@code attempt} counts from 1. */
public record OutboundMessage(long id, UUID traceId, String chatId, String text, boolean report, int attempt) {
}
