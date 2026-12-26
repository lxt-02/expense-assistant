package com.expenseassistant.parser;

import com.expenseassistant.category.Category;
import com.expenseassistant.ledger.LedgerRules;
import com.expenseassistant.parser.DateReader.FoundDate;
import com.expenseassistant.parser.MoneyReader.Amount;
import com.expenseassistant.parser.MoneyReader.Kind;
import com.expenseassistant.parser.ParseResult.NeedsClarification;
import com.expenseassistant.parser.ParseResult.NotUnderstood;
import com.expenseassistant.parser.ParseResult.Reason;
import com.expenseassistant.parser.ParseResult.Understood;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Reads simple messages such as "ăn trưa 45k, đổ xăng 70k" without AI. When in doubt it
 * does not guess: it asks back or reports that it did not understand.
 */
@Component
public class MessageParser {

    /** Placeholders for text that was already read; the length of the text never changes. */
    private static final char AMOUNT_MARK = '\u0000';
    private static final char DATE_MARK = '\u0001';

    /** A comma between two digits belongs to a number. */
    private static final Pattern ITEM_SEPARATOR = Pattern.compile("[;\\n+]|(?<!\\d),|,(?!\\d)");
    private static final VietnamesePattern QUESTION = VietnamesePattern.of("\\?|(?<!\\p{L})bao nhiêu(?!\\p{L})");

    /** Words that change the amount or date in a way these rules do not support. */
    private static final VietnamesePattern UNSUPPORTED = VietnamesePattern.of(
            "(?<!\\p{L})(?:"
                    + "trăm|chục|mươi|nghìn|ngàn|triệu|tỷ|rưỡi|rưởi|mỗi"
                    + "|ngày\\s*\\d|thứ\\s*(?:hai|ba|tư|năm|sáu|bảy|\\d)|chủ nhật"
                    + "|(?:ngày|tuần|tháng|năm|hôm) (?:trước|sau|nọ)"
                    + "|(?:ngày|sáng|trưa|chiều|tối) mai"
                    + ")(?!\\p{L})",
            "(?<!\\p{L})(?:"
                    + "nghin|trieu|ruoi"
                    + "|ngay\\s*\\d|thu\\s*(?:hai|ba|tu|nam|sau|bay|\\d)|chu nhat"
                    + "|(?:ngay|tuan|thang|nam|hom) (?:truoc|sau|no)"
                    + "|(?:ngay|sang|trua|chieu|toi) mai"
                    + ")(?!\\p{L})|\\d\\s*(?:tram|chuc)(?!\\p{L})");
    /** Ranges, multiplications, divisions and slang amounts: 40-50k, 45k x 2, 100k/2, 2 củ. */
    private static final VietnamesePattern CALCULATION = VietnamesePattern.of(
            "\\d\\s*(?:[-–~x*×]|đến|tới)\\s*\\x00|\\x00\\s*[x*×]\\s*\\d|/\\s*\\d|\\d\\s*/"
                    + "|\\d\\s*(?:củ|xị|lít|chai)(?!\\p{L})\\s*(?:\\x00|\\d|$)");

    private static final VietnamesePattern LEADING_FILLER =
            VietnamesePattern.of("^(?:[^\\p{L}\\p{N}]+|(?:và|rồi|hết|là)(?!\\p{L}))+");
    private static final VietnamesePattern TRAILING_FILLER =
            VietnamesePattern.of("(?:[^\\p{L}\\p{N})]+|(?<!\\p{L})(?:và|rồi|hết|mất|là|nhé|nha))+$");
    /** "sửa 50k" and "không, 50k" are commands and answers (see ShortMessageReader), not new entries. */
    private static final VietnamesePattern COMMAND = VietnamesePattern.of(
            "(?:sửa|hủy|huỷ|xóa|xoá)(?: (?:lại|thành|khoản|số))*(?: \\d+)?|đúng|đúng rồi|không|không phải|sai");

    /**
     * @param today      the date Zalo received the message, in Vietnamese time
     * @param categories all categories of the user who sent the message
     */
    public ParseResult parse(String message, LocalDate today, List<Category> categories) {
        String text = VietnameseText.normalize(message);
        boolean accented = VietnameseText.hasAccents(text);
        if (QUESTION.matcher(VietnameseText.lower(text), accented).find()) {
            return new NotUnderstood();
        }

        List<Item> items = new ArrayList<>();
        LocalDate currentDate = null;
        NeedsClarification clarification = null;
        for (TextRange range : split(text)) {
            String part = text.substring(range.start(), range.end());
            if (part.isBlank()) {
                continue;
            }
            Part read = readPart(part, accented, today);
            if (read == null) {
                return new NotUnderstood();
            }
            if (clarification == null) {
                clarification = read.clarificationIn(text, range.start());
            }
            if (read.date() != null) {
                // "ăn trưa 45k, hôm qua": a date on its own also covers what came before it
                if (read.items().isEmpty() && currentDate == null) {
                    for (Item item : items) {
                        item.date = read.date();
                    }
                }
                currentDate = read.date();
            }
            for (Item item : read.items()) {
                item.date = currentDate == null ? today : currentDate;
                items.add(item);
            }
        }

        if (clarification != null) {
            return clarification;
        }
        if (items.isEmpty()) {
            return new NotUnderstood();
        }
        List<ParsedEntry> entries = new ArrayList<>();
        for (Item item : items) {
            if (!LedgerRules.isAmountAllowed(item.amount)) {
                return new NeedsClarification(Reason.INVALID_AMOUNT, item.description);
            }
            if (!LedgerRules.isDateAllowed(item.date, today)) {
                return new NeedsClarification(Reason.INVALID_DATE, item.description);
            }
            Category category = CategoryMatcher.match(
                    VietnameseText.lower(item.description), accented, categories);
            entries.add(new ParsedEntry(category, item.amount, item.description, item.date));
        }
        return new Understood(List.copyOf(entries));
    }

    private static List<TextRange> split(String text) {
        List<TextRange> ranges = new ArrayList<>();
        var separator = ITEM_SEPARATOR.matcher(text);
        int start = 0;
        while (separator.find()) {
            ranges.add(new TextRange(start, separator.start()));
            start = separator.end();
        }
        ranges.add(new TextRange(start, text.length()));
        return ranges;
    }

    /** Reads the text between two separators; null means it is not understood. */
    private Part readPart(String part, boolean accented, LocalDate today) {
        String lower = VietnameseText.lower(part);
        StringBuilder masked = new StringBuilder(lower);

        List<FoundDate> dates = DateReader.read(lower, accented, today);
        if (dates.size() > 1) {
            return null;
        }
        for (FoundDate date : dates) {
            mask(masked, date.start(), date.end(), DATE_MARK);
        }

        List<Amount> amounts = MoneyReader.read(masked.toString(), accented);
        List<Amount> exact = amounts.stream().filter(amount -> amount.kind() == Kind.EXACT).toList();
        for (Amount amount : amounts) {
            if (amount.kind() != Kind.BARE) {
                mask(masked, amount.start(), amount.end(), AMOUNT_MARK);
            }
        }
        if (UNSUPPORTED.matcher(masked.toString(), accented).find()
                || CALCULATION.matcher(masked.toString(), accented).find()) {
            return null;
        }

        String wholeDescription = describe(part, masked, 0, part.length(), accented);
        if (!dates.isEmpty() && dates.getFirst().date() == null) {
            return Part.invalidDate(wholeDescription);
        }
        LocalDate date = dates.isEmpty() ? null : dates.getFirst().date();

        for (Amount amount : amounts) {
            if (amount.kind() == Kind.UNCLEAR) {
                return Part.unclearAmount(wholeDescription, amount);
            }
        }
        if (exact.isEmpty()) {
            return readWithoutExactAmount(part, masked, amounts, wholeDescription, date, accented);
        }
        if (exact.size() == 1) {
            if (wholeDescription.isEmpty()
                    || COMMAND.matcher(VietnameseText.lower(wholeDescription), accented).matches()) {
                return null;
            }
            return Part.understood(List.of(new Item(wholeDescription, exact.getFirst().value())), date);
        }
        return readSeveral(part, masked, exact, date, accented);
    }

    private Part readWithoutExactAmount(String part, StringBuilder masked, List<Amount> amounts,
            String description, LocalDate date, boolean accented) {
        if (amounts.isEmpty()) {
            // A date on its own is fine, any other text without a number is not
            return date != null && description.isEmpty() ? Part.understood(List.of(), date) : null;
        }
        // "cà phê 45" probably misses its unit; "5 người đi chơi" is something else
        Amount last = amounts.getLast();
        String before = describe(part, masked, 0, last.start(), accented);
        String after = describe(part, masked, last.end(), part.length(), accented);
        boolean phoneNumber = part.charAt(last.start()) == '0';
        if (before.isEmpty() || !after.isEmpty() || phoneNumber
                || COMMAND.matcher(VietnameseText.lower(before), accented).matches()) {
            return null;
        }
        return Part.unclearAmount(before, last);
    }

    /** "bún 30k trà 20k" or "30k bún 20k trà": every amount needs its own description. */
    private Part readSeveral(String part, StringBuilder masked, List<Amount> exact, LocalDate date,
            boolean accented) {
        boolean amountFirst = describe(part, masked, 0, exact.getFirst().start(), accented).isEmpty();
        List<Item> items = new ArrayList<>();
        for (int i = 0; i < exact.size(); i++) {
            int start;
            int end;
            if (amountFirst) {
                start = exact.get(i).end();
                end = i + 1 < exact.size() ? exact.get(i + 1).start() : part.length();
            } else {
                start = i == 0 ? 0 : exact.get(i - 1).end();
                end = exact.get(i).start();
            }
            String description = describe(part, masked, start, end, accented);
            if (description.isEmpty()) {
                return null;
            }
            items.add(new Item(description, exact.get(i).value()));
        }
        boolean textLeft = !amountFirst
                && !describe(part, masked, exact.getLast().end(), part.length(), accented).isEmpty();
        return textLeft ? null : Part.understood(items, date);
    }

    /** The text of a range without amounts, dates and filler words, starting with a capital letter. */
    private static String describe(String part, StringBuilder masked, int start, int end, boolean accented) {
        StringBuilder words = new StringBuilder();
        for (int i = start; i < end; i++) {
            char mark = masked.charAt(i);
            words.append(mark == AMOUNT_MARK || mark == DATE_MARK ? ' ' : part.charAt(i));
        }
        String description = words.toString().replaceAll("\\s+", " ").strip();

        var leading = LEADING_FILLER.matcher(VietnameseText.lower(description), accented);
        if (leading.find()) {
            description = description.substring(leading.end());
        }
        var trailing = TRAILING_FILLER.matcher(VietnameseText.lower(description), accented);
        if (trailing.find()) {
            description = description.substring(0, trailing.start());
        }
        if (description.isEmpty()) {
            return description;
        }
        if (description.length() > LedgerRules.MAX_DESCRIPTION_LENGTH) {
            description = description.substring(0, LedgerRules.MAX_DESCRIPTION_LENGTH).strip();
        }
        return Character.toUpperCase(description.charAt(0)) + description.substring(1);
    }

    private static void mask(StringBuilder text, int start, int end, char mark) {
        for (int i = start; i < end; i++) {
            text.setCharAt(i, mark);
        }
    }

    private static final class Item {

        private final String description;
        private final long amount;
        private LocalDate date;

        private Item(String description, long amount) {
            this.description = description;
            this.amount = amount;
        }
    }

    private record TextRange(int start, int end) {
    }

    /** {@code problem} is null when the part is understood; the amount belongs to an ambiguous amount only. */
    private record Part(List<Item> items, LocalDate date, Reason problem, String description, Amount amount) {

        private static Part understood(List<Item> items, LocalDate date) {
            return new Part(items, date, null, null, null);
        }

        private static Part invalidDate(String description) {
            return new Part(List.of(), null, Reason.INVALID_DATE, description, null);
        }

        private static Part unclearAmount(String description, Amount amount) {
            return new Part(List.of(), null, Reason.AMBIGUOUS_AMOUNT, description, amount);
        }

        private NeedsClarification clarificationIn(String text, int partStart) {
            if (problem == null) {
                return null;
            }
            return amount == null
                    ? new NeedsClarification(problem, description)
                    : new NeedsClarification(problem, description, amount.value(),
                            text.substring(0, partStart + amount.start()),
                            text.substring(partStart + amount.end()));
        }
    }
}
