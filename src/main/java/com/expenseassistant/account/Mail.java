package com.expenseassistant.account;

/** Published in a transaction and sent after it committed. */
public record Mail(String to, String subject, String text) {
}
