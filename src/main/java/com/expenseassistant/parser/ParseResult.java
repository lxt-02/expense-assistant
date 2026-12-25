package com.expenseassistant.parser;

import java.util.List;

/** All entries of a message are understood, or none is recorded. */
public sealed interface ParseResult {

    record Understood(List<ParsedEntry> entries) implements ParseResult {
    }

    /**
     * The user must be asked about one item.
     *
     * @param suggestedAmount a guess to confirm, such as 45,000 for "cà phê 45"; null if there is none
     * @param textBefore      for an ambiguous amount: the message up to that amount, otherwise null
     * @param textAfter       for an ambiguous amount: the message after that amount, otherwise null
     */
    record NeedsClarification(Reason reason, String description, Long suggestedAmount,
            String textBefore, String textAfter) implements ParseResult {

        NeedsClarification(Reason reason, String description) {
            this(reason, description, null, null, null);
        }
    }

    /** The rules cannot read the message; it goes to the AI later. */
    record NotUnderstood() implements ParseResult {
    }

    enum Reason {
        AMBIGUOUS_AMOUNT,
        INVALID_AMOUNT,
        INVALID_DATE
    }
}
