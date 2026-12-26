package com.expenseassistant.conversation;

import com.expenseassistant.category.Category;
import java.time.LocalDate;
import java.util.List;

/**
 * Ends the transaction without any change, so the AI is asked while no transaction is open.
 * Afterwards the message is handled again with the answer.
 */
class AiNeededException extends RuntimeException {

    private final transient Long userId;
    private final transient LocalDate messageDate;
    private final transient List<Category> categories;

    AiNeededException(Long userId, LocalDate messageDate, List<Category> categories) {
        super("The rules do not understand the message", null, false, false);
        this.userId = userId;
        this.messageDate = messageDate;
        this.categories = categories;
    }

    Long userId() {
        return userId;
    }

    LocalDate messageDate() {
        return messageDate;
    }

    List<Category> categories() {
        return categories;
    }
}
