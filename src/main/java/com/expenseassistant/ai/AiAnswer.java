package com.expenseassistant.ai;

import java.util.List;

/** The JSON of the AI as it is written, before any check (AI-01). */
record AiAnswer(Intent intent, List<Entry> entries, Question question, String clarification) {

    enum Intent {
        RECORD,
        QUESTION,
        CLARIFY,
        UNRELATED
    }

    record Entry(String description, Long amount, String date, String category) {
    }

    record Question(String kind, String period, String comparedWith, String category, String type) {
    }
}
