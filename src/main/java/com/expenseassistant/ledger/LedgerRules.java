package com.expenseassistant.ledger;

import java.time.LocalDate;

/** Limits every entry must respect, however it is recorded (BR-07). */
public final class LedgerRules {

    public static final long MIN_AMOUNT = 1;
    public static final long MAX_AMOUNT = 10_000_000_000L;
    /** In a chat, amounts from here on are only saved after a confirmation (BR-06). */
    public static final long CONFIRMATION_AMOUNT = 10_000_000;
    public static final int MAX_DESCRIPTION_LENGTH = 200;

    private LedgerRules() {
    }

    public static boolean isAmountAllowed(long amount) {
        return amount >= MIN_AMOUNT && amount <= MAX_AMOUNT;
    }

    public static boolean isDateAllowed(LocalDate date, LocalDate today) {
        return !date.isAfter(today) && !date.isBefore(today.minusYears(1));
    }
}
