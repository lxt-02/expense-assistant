package com.expenseassistant.parser;

import com.expenseassistant.ledger.LedgerRules;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds amounts such as 45k, 45.000, 1tr2 and "2 triệu rưỡi" in a lower-case text. */
final class MoneyReader {

    enum Kind {
        /** The amount is certain. */
        EXACT,
        /** Looks like money, but can be read in more than one way. */
        UNCLEAR,
        /** A number without unit: maybe money, maybe a quantity. */
        BARE
    }

    /** {@code value} is null when there is no sensible guess. */
    record Amount(int start, int end, Kind kind, Long value) {
    }

    private static final long THOUSAND = 1_000;
    private static final long MILLION = 1_000_000;
    private static final long BILLION = 1_000_000_000;

    private static final Pattern NUMBER = Pattern.compile("(?<![\\p{L}\\p{N}])\\d+(?:[.,]\\d+)*");
    private static final Pattern GROUPED = Pattern.compile("[1-9]\\d{0,2}(?:[.,]\\d{3})+");
    private static final Pattern DECIMAL = Pattern.compile("\\d+[.,]\\d{1,2}");
    private static final Pattern WHOLE = Pattern.compile("\\d+");

    // "ti" is left out of the plain spelling: "2 ti vi" is two televisions, not two billion
    private static final VietnamesePattern UNIT = VietnamesePattern.of(
            "\\s*(k|nghìn|ngàn|tr|triệu|tỷ|tỉ|đồng|đ|vnđ|vnd)(?!\\p{L})",
            "\\s*(k|nghin|ngan|tr|trieu|ty|dong|d|vnd)(?!\\p{L})");
    private static final VietnamesePattern HALF = VietnamesePattern.of("\\s*(?:rưỡi|rưởi)(?!\\p{L})");
    private static final VietnamesePattern THOUSANDS_AFTER_MILLIONS =
            VietnamesePattern.of("\\s*(\\d{1,3})\\s*(?:k|nghìn|ngàn)(?![\\p{L}\\p{N}])");
    private static final Pattern ATTACHED_FRACTION = Pattern.compile("(\\d{1,3})(?![\\p{L}\\p{N}])");
    private static final Pattern SEPARATE_FRACTION = Pattern.compile("\\s+(\\d{1,3})(?![\\p{L}\\p{N}])");
    private static final VietnamesePattern CURRENCY = VietnamesePattern.of("\\s*(?:đồng|đ|vnđ|vnd)(?!\\p{L})");

    private final String text;
    private final boolean accented;

    private MoneyReader(String text, boolean accented) {
        this.text = text;
        this.accented = accented;
    }

    static List<Amount> read(String text, boolean accented) {
        return new MoneyReader(text, accented).readAll();
    }

    private List<Amount> readAll() {
        List<Amount> amounts = new ArrayList<>();
        Matcher number = NUMBER.matcher(text);
        int position = 0;
        while (number.find(position)) {
            Matcher unit = matchAt(UNIT.matcher(text, accented), number.end());
            Amount amount;
            if (unit != null) {
                amount = withUnit(number, unitValue(unit.group(1)), unit.end());
            } else if (isLetterAt(number.end())) {
                // Part of a word such as "7up"
                amount = null;
            } else {
                amount = withoutUnit(number);
            }
            if (amount != null) {
                amounts.add(amount);
            }
            position = amount == null ? number.end() : amount.end();
        }
        return amounts;
    }

    private Amount withoutUnit(Matcher number) {
        String digits = number.group();
        if (GROUPED.matcher(digits).matches()) {
            return exact(number.start(), number.end(), parseGrouped(digits));
        }
        if (WHOLE.matcher(digits).matches() && !digits.startsWith("0")) {
            BigDecimal value = new BigDecimal(digits);
            // 45000 is a full amount. 2026 is not, because the smallest note is 500 đ
            if (value.compareTo(BigDecimal.valueOf(THOUSAND)) >= 0
                    && value.remainder(BigDecimal.valueOf(500)).signum() == 0) {
                return exact(number.start(), number.end(), value);
            }
            if (value.compareTo(BigDecimal.valueOf(THOUSAND)) < 0) {
                return new Amount(number.start(), number.end(), Kind.BARE, value.longValue() * THOUSAND);
            }
        }
        return new Amount(number.start(), number.end(), Kind.BARE, null);
    }

    private Amount withUnit(Matcher number, long unit, int unitEnd) {
        String digits = number.group();
        int start = number.start();
        if (unit == 1) {
            if (GROUPED.matcher(digits).matches()) {
                return exact(start, unitEnd, parseGrouped(digits));
            }
            return WHOLE.matcher(digits).matches()
                    ? exact(start, unitEnd, new BigDecimal(digits))
                    : unclear(start, unitEnd, null);
        }

        boolean whole = WHOLE.matcher(digits).matches();
        if (!whole && !DECIMAL.matcher(digits).matches()) {
            // 1.200k can be 1,200 or 1,200,000
            return unclear(start, unitEnd, null);
        }
        BigDecimal value = new BigDecimal(digits.replace(',', '.')).multiply(BigDecimal.valueOf(unit));

        Matcher half = matchAt(HALF.matcher(text, accented), unitEnd);
        if (half != null) {
            return exact(start, skipCurrency(half.end()), value.add(BigDecimal.valueOf(unit / 2)));
        }
        if (unit == MILLION) {
            Matcher thousands = matchAt(THOUSANDS_AFTER_MILLIONS.matcher(text, accented), unitEnd);
            if (thousands != null) {
                BigDecimal rest = new BigDecimal(thousands.group(1)).multiply(BigDecimal.valueOf(THOUSAND));
                return exact(start, skipCurrency(thousands.end()), value.add(rest));
            }
        }
        Matcher attached = matchAt(ATTACHED_FRACTION.matcher(text), unitEnd);
        if (attached != null) {
            return whole
                    ? exact(start, skipCurrency(attached.end()), value.add(fraction(attached.group(1), unit)))
                    : unclear(start, attached.end(), null);
        }
        if (unitEnd < text.length() && Character.isDigit(text.charAt(unitEnd))) {
            return unclear(start, unitEnd, null);
        }
        if (unit >= MILLION) {
            // "1 triệu 2" is usually 1,200,000, but in "1 triệu 2 cái" the 2 is a quantity
            Matcher separate = matchAt(SEPARATE_FRACTION.matcher(text), unitEnd);
            if (separate != null) {
                return unclear(start, separate.end(), value.add(fraction(separate.group(1), unit)));
            }
        }
        return exact(start, skipCurrency(unitEnd), value);
    }

    private long unitValue(String unit) {
        return switch (VietnameseText.removeAccents(unit)) {
            case "k", "nghin", "ngan" -> THOUSAND;
            case "tr", "trieu" -> MILLION;
            case "ty", "ti" -> BILLION;
            default -> 1;
        };
    }

    /** The 25 of 1tr25 is 0.25 of the unit. */
    private static BigDecimal fraction(String digits, long unit) {
        return new BigDecimal("0." + digits).multiply(BigDecimal.valueOf(unit));
    }

    private static BigDecimal parseGrouped(String digits) {
        return new BigDecimal(digits.replaceAll("[.,]", ""));
    }

    private int skipCurrency(int position) {
        Matcher currency = matchAt(CURRENCY.matcher(text, accented), position);
        return currency == null ? position : currency.end();
    }

    private boolean isLetterAt(int position) {
        return position < text.length() && Character.isLetter(text.charAt(position));
    }

    private Matcher matchAt(Matcher matcher, int position) {
        matcher.region(position, text.length());
        return matcher.lookingAt() ? matcher : null;
    }

    private static Amount exact(int start, int end, BigDecimal value) {
        return new Amount(start, end, Kind.EXACT, toLong(value));
    }

    private static Amount unclear(int start, int end, BigDecimal guess) {
        return new Amount(start, end, Kind.UNCLEAR, guess == null ? null : toLong(guess));
    }

    /** Anything above the allowed maximum becomes one value that the rules reject. */
    private static long toLong(BigDecimal value) {
        return value.min(BigDecimal.valueOf(LedgerRules.MAX_AMOUNT + 1)).longValue();
    }
}
