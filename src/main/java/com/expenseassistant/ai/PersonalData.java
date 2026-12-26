package com.expenseassistant.ai;

import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/** Hides what the AI does not need to know (AI-05). */
final class PersonalData {

    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+");
    private static final Pattern PHONE = Pattern.compile("(?<![\\d.,])(?:\\+84|0)(?:[ .-]?\\d){8,10}(?!\\d)");
    private static final Pattern CARD = Pattern.compile("(?<!\\d)\\d{4}(?:[ -]\\d{4}){2,4}(?!\\d)");
    private static final Pattern LONG_NUMBER = Pattern.compile("(?<![\\d.,])\\d{9,}(?!\\d)");
    private static final int LONGEST_AMOUNT = 11;

    private PersonalData() {
    }

    static String mask(String message) {
        String text = EMAIL.matcher(message).replaceAll("[email]");
        text = PHONE.matcher(text).replaceAll("[số điện thoại]");
        text = CARD.matcher(text).replaceAll("[số tài khoản]");
        return LONG_NUMBER.matcher(text).replaceAll(PersonalData::maskAccount);
    }

    /** 100000000 is an amount, 1903456789012 is an account. */
    private static String maskAccount(MatchResult number) {
        String digits = number.group();
        boolean amount = digits.length() <= LONGEST_AMOUNT && digits.endsWith("000");
        return amount ? digits : "[số tài khoản]";
    }
}
