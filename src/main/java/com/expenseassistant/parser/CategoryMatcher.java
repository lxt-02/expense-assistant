package com.expenseassistant.parser;

import com.expenseassistant.category.Category;
import com.expenseassistant.category.EntryType;
import java.util.List;

/** Picks a category from the keywords in a description. */
final class CategoryMatcher {

    /** With these verbs the user pays, even if the text contains an income word such as "lương". */
    private static final VietnamesePattern PAYING =
            VietnamesePattern.of("^(?:trả|đóng|nộp|mua|chi|tặng|cho|gửi)(?!\\p{L}).*");

    private CategoryMatcher() {
    }

    /** The longest keyword wins; for equal lengths the one that comes last in the text. */
    static Category match(String description, boolean accented, List<Category> categories) {
        boolean paying = PAYING.matcher(description, accented).matches();
        Category best = null;
        int bestLength = 0;
        int bestPosition = -1;
        for (Category category : categories) {
            if (paying && category.getType() == EntryType.INCOME) {
                continue;
            }
            for (String keyword : category.getKeywords()) {
                String word = VietnameseText.lower(VietnameseText.normalize(keyword));
                if (!accented) {
                    word = VietnameseText.removeAccents(word);
                }
                int position = lastWordIndex(description, word);
                if (position >= 0 && (word.length() > bestLength
                        || word.length() == bestLength && position > bestPosition)) {
                    best = category;
                    bestLength = word.length();
                    bestPosition = position;
                }
            }
        }
        return best != null ? best : expenseFallback(categories);
    }

    private static Category expenseFallback(List<Category> categories) {
        return categories.stream()
                .filter(category -> category.isFallback() && category.getType() == EntryType.EXPENSE)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("User has no fallback expense category"));
    }

    private static int lastWordIndex(String text, String word) {
        if (word.isEmpty()) {
            return -1;
        }
        int position = text.lastIndexOf(word);
        while (position >= 0) {
            int end = position + word.length();
            boolean startsWord = position == 0 || !Character.isLetterOrDigit(text.charAt(position - 1));
            boolean endsWord = end == text.length() || !Character.isLetterOrDigit(text.charAt(end));
            if (startsWord && endsWord) {
                return position;
            }
            position = text.lastIndexOf(word, position - 1);
        }
        return -1;
    }
}
