package com.expenseassistant.parser;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Every amount a message can mean, written with digits or with words. An amount from the AI is
 * only accepted if it is one of them (AI-03).
 */
public final class AmountEvidence {

    private static final long THOUSAND = 1_000;
    private static final long MILLION = 1_000_000;

    private static final Pattern TOKEN = Pattern.compile("\\d+(?:[.,]\\d+)?|\\p{L}+");
    private static final Pattern SMALL_NUMBER = Pattern.compile("\\d{1,3}");
    private static final Pattern DECIMAL = Pattern.compile("(\\d{1,3})[.,](\\d{1,2})");

    private static final Map<String, Integer> DIGITS = Map.ofEntries(
            Map.entry("một", 1), Map.entry("mốt", 1), Map.entry("hai", 2), Map.entry("ba", 3), Map.entry("bốn", 4),
            Map.entry("tư", 4), Map.entry("năm", 5), Map.entry("lăm", 5), Map.entry("nhăm", 5), Map.entry("sáu", 6),
            Map.entry("bảy", 7), Map.entry("bẩy", 7), Map.entry("tám", 8), Map.entry("chín", 9));
    private static final Map<String, Long> UNITS = Map.ofEntries(
            Map.entry("k", THOUSAND), Map.entry("nghìn", THOUSAND), Map.entry("ngàn", THOUSAND),
            Map.entry("cành", THOUSAND), Map.entry("ca", THOUSAND),
            Map.entry("lít", 100 * THOUSAND), Map.entry("xị", 100 * THOUSAND), Map.entry("lốp", 100 * THOUSAND),
            Map.entry("tr", MILLION), Map.entry("triệu", MILLION), Map.entry("củ", MILLION),
            Map.entry("chai", MILLION),
            Map.entry("tỷ", 1_000 * MILLION), Map.entry("tỉ", 1_000 * MILLION), Map.entry("tỏi", 1_000 * MILLION));

    private final List<String> tokens;
    private final Map<String, Integer> digits;
    private final Map<String, Long> units;
    private final boolean accented;
    private int position;

    private AmountEvidence(String text, boolean accented) {
        this.accented = accented;
        this.digits = accented ? DIGITS : withoutAccents(DIGITS);
        this.units = accented ? UNITS : withoutAccents(UNITS);
        this.tokens = new ArrayList<>();
        Matcher matcher = TOKEN.matcher(text);
        while (matcher.find()) {
            tokens.add(matcher.group());
        }
    }

    /** Each possible amount with the number of places where the message names it. */
    public static Map<Long, Integer> find(String message) {
        String normalized = VietnameseText.normalize(message);
        boolean accented = VietnameseText.hasAccents(normalized);
        String text = VietnameseText.lower(normalized);
        Map<Long, Integer> inDigits = new HashMap<>();
        for (MoneyReader.Amount amount : MoneyReader.read(text, accented)) {
            if (amount.value() != null) {
                inDigits.merge(amount.value(), 1, Integer::sum);
            }
        }
        Map<Long, Integer> all = new AmountEvidence(text, accented).findInWords();
        inDigits.forEach((value, count) -> all.merge(value, count, Math::max));
        return all;
    }

    private Map<Long, Integer> findInWords() {
        Map<Long, Integer> values = new HashMap<>();
        while (position < tokens.size()) {
            int start = position;
            Long value = readAmount();
            if (value == null) {
                position = start + 1;
                continue;
            }
            values.merge(value, 1, Integer::sum);
            if (value < THOUSAND) {
                // "ba chục" is 30,000 in daily prices
                values.merge(value * THOUSAND, 1, Integer::sum);
            }
        }
        return values;
    }

    /** "hai triệu ba trăm nghìn", "2 củ rưỡi", "ba chục"; null if there is no number here. */
    private Long readAmount() {
        Long decimal = readDecimal();
        if (decimal != null) {
            return decimal;
        }
        long total = 0;
        long lastUnit = Long.MAX_VALUE;
        boolean found = false;
        while (position < tokens.size()) {
            int start = position;
            Long number = readBelowThousand();
            Long unit = position < tokens.size() ? units.get(tokens.get(position)) : null;
            if (number == null && (unit == null || found || !startsWithUnit())) {
                break;
            }
            if (unit == null) {
                if (!found) {
                    return number;
                }
                // "một triệu hai" is 1,200,000 and "một triệu hai trăm" as well
                long rest = number < 10 ? number * lastUnit / 10 : number * lastUnit / THOUSAND;
                if (lastUnit < MILLION) {
                    position = start;
                    break;
                }
                return total + rest;
            }
            if (unit >= lastUnit) {
                position = start;
                break;
            }
            position++;
            total += (number == null ? 1 : number) * unit;
            lastUnit = unit;
            found = true;
            if (takeHalf()) {
                return total + unit / 2;
            }
        }
        return found ? total : null;
    }

    /** "triệu rưỡi" means one and a half; other units need a number. */
    private boolean startsWithUnit() {
        return units.get(tokens.get(position)) >= MILLION
                && position + 1 < tokens.size() && isHalf(tokens.get(position + 1));
    }

    private Long readDecimal() {
        Matcher number = DECIMAL.matcher(tokens.get(position));
        if (!number.matches() || position + 1 == tokens.size() || !units.containsKey(tokens.get(position + 1))) {
            return null;
        }
        long unit = units.get(tokens.get(position + 1));
        position += 2;
        long fraction = Long.parseLong(number.group(2)) * unit / (number.group(2).length() == 1 ? 10 : 100);
        return Long.parseLong(number.group(1)) * unit + fraction;
    }

    /** A number up to 999: "45", "hai lăm", "ba chục", "mười hai", "trăm rưỡi", "ba trăm hai". */
    private Long readBelowThousand() {
        int start = position;
        Long first = readBelowHundred();
        if (takeWord("trăm")) {
            long hundreds = (first == null ? 1 : first) * 100;
            if (takeHalf()) {
                return hundreds + 50;
            }
            if (takeWord("linh") || takeWord("lẻ")) {
                Integer digit = takeDigit();
                return hundreds + (digit == null ? 0 : digit);
            }
            int restStart = position;
            Long rest = readBelowHundred();
            if (rest == null) {
                return hundreds;
            }
            boolean singleDigit = position == restStart + 1 && rest < 10;
            return hundreds + (singleDigit ? rest * 10 : rest);
        }
        if (first == null) {
            position = start;
        }
        return first;
    }

    private Long readBelowHundred() {
        if (position >= tokens.size()) {
            return null;
        }
        if (SMALL_NUMBER.matcher(tokens.get(position)).matches()) {
            long number = Long.parseLong(tokens.get(position++));
            return takeTen() ? number * 10 : number;
        }
        if (takeWord("mười")) {
            Integer ones = takeDigit();
            return 10L + (ones == null ? 0 : ones);
        }
        if (takeWord("chục")) {
            return 10L;
        }
        Integer tens = takeDigit();
        if (tens == null) {
            return null;
        }
        if (takeTen()) {
            Integer ones = takeDigit();
            return tens * 10L + (ones == null ? 0 : ones);
        }
        Integer ones = takeDigit();
        return ones == null ? (long) tens : tens * 10L + ones;
    }

    private boolean takeTen() {
        return takeWord("chục") || takeWord("mươi");
    }

    private boolean takeHalf() {
        if (position < tokens.size() && isHalf(tokens.get(position))) {
            position++;
            return true;
        }
        return false;
    }

    private boolean isHalf(String token) {
        return token.equals(spelling("rưỡi")) || token.equals(spelling("rưởi"));
    }

    private boolean takeWord(String word) {
        if (position < tokens.size() && tokens.get(position).equals(spelling(word))) {
            position++;
            return true;
        }
        return false;
    }

    private Integer takeDigit() {
        Integer digit = position < tokens.size() ? digits.get(tokens.get(position)) : null;
        if (digit != null) {
            position++;
        }
        return digit;
    }

    private String spelling(String word) {
        return accented ? word : VietnameseText.removeAccents(word);
    }

    private static <T> Map<String, T> withoutAccents(Map<String, T> words) {
        return words.entrySet().stream().collect(Collectors.toMap(
                word -> VietnameseText.removeAccents(word.getKey()), Map.Entry::getValue, (first, same) -> first));
    }
}
