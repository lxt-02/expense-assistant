package com.expenseassistant.ai;

/** A model that answers with JSON. It has no tools, so it cannot read or change any data (AI-06). */
public interface LanguageModel {

    /** Token counts are null when the provider does not report them. */
    record Answer(String text, Integer inputTokens, Integer outputTokens) {
    }

    String name();

    /** Throws a runtime exception when the provider does not answer in time. */
    Answer answer(String instructions, String message);
}
