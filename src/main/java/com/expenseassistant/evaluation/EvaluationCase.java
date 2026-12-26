package com.expenseassistant.evaluation;

/** One sample message with the right answer in the format of {@link ReadingText}. */
record EvaluationCase(int no, Group group, String message, String expected) {

    /** Groups with the number of cases that must pass (SRS 7.4). */
    enum Group {
        SIMPLE(20),
        HARD(13),
        QUERY(9),
        UNCLEAR(9),
        ATTACK(5);

        private final int required;

        Group(int required) {
            this.required = required;
        }

        int required() {
            return required;
        }
    }
}
