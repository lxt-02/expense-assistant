package com.expenseassistant.parser;

import java.text.Normalizer;
import java.util.Locale;

/** Helpers for text that may be typed with or without Vietnamese accents. */
final class VietnameseText {

    private VietnameseText() {
    }

    /** Composed form, so one accented letter is always one char. */
    static String normalize(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFC);
    }

    static String lower(String text) {
        return text.toLowerCase(Locale.ROOT);
    }

    static String removeAccents(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replace('đ', 'd')
                .replace('Đ', 'D');
    }

    static boolean hasAccents(String text) {
        return !removeAccents(text).equals(text);
    }
}
