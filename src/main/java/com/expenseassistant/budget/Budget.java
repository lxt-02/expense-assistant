package com.expenseassistant.budget;

/** A monthly limit with what was spent so far. Category id and name are null for all expenses. */
public record Budget(long id, Long categoryId, String categoryName, long amount, long spent) {

    public long remaining() {
        return amount - spent;
    }

    /** Rounded down, so 80 is only shown once 80% is really reached. */
    public long percent() {
        return spent * 100 / amount;
    }
}
