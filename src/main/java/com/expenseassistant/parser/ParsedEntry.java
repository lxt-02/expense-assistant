package com.expenseassistant.parser;

import com.expenseassistant.category.Category;
import java.time.LocalDate;

/** An entry read from a message, not saved yet. Its type is the type of the category. */
public record ParsedEntry(Category category, long amount, String description, LocalDate date) {
}
