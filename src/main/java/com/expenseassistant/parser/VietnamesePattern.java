package com.expenseassistant.parser;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A pattern with two spellings. People type either with accents or without any, and many words
 * only differ by accents ("tỉ" and "ti"), so the plain spelling is only used on plain messages.
 */
record VietnamesePattern(Pattern accented, Pattern plain) {

    /** The plain spelling is the accented one with its accents removed. */
    static VietnamesePattern of(String regex) {
        return of(regex, VietnameseText.removeAccents(regex));
    }

    static VietnamesePattern of(String accentedRegex, String plainRegex) {
        return new VietnamesePattern(Pattern.compile(accentedRegex), Pattern.compile(plainRegex));
    }

    Matcher matcher(String text, boolean accentedText) {
        return (accentedText ? accented : plain).matcher(text);
    }
}
