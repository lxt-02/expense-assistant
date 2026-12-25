package com.expenseassistant.zalo;

/** A message waiting to be sent. {@code attempt} counts from 1. */
public record OutboundMessage(long id, String chatId, String text, int attempt) {
}
