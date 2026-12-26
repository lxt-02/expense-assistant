package com.expenseassistant.parser;

/** What a message means, whether the rules or the AI read it. Nothing is recorded yet. */
public sealed interface Reading {

    /** Entries to record, or a question about one of them. */
    record Entries(ParseResult result) implements Reading {
    }

    record Question(StatisticsQuestion question) implements Reading {
    }

    /** A question about something the bot cannot answer. */
    record UnsupportedQuestion() implements Reading {
    }

    /** Something is missing. {@code question} asks the user for it. */
    record Unclear(String question) implements Reading {
    }

    /** Has nothing to do with money. */
    record Unrelated() implements Reading {
    }

    record NotUnderstood() implements Reading {
    }

    /** True when the AI may understand more. */
    default boolean isIncomplete() {
        return this instanceof NotUnderstood || this instanceof UnsupportedQuestion;
    }
}
