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
     */
    record NeedsClarification(Reason reason, String description, Long suggestedAmount) implements ParseResult {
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
