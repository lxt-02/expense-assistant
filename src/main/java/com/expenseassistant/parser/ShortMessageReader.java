package com.expenseassistant.parser;

import com.expenseassistant.parser.MoneyReader.Amount;
import com.expenseassistant.parser.MoneyReader.Kind;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Matcher;

/**
 * Reads answers and commands: "đúng", "không", "hủy", "sửa 50k", "50k" and "số 2".
 * Only a message that says nothing else matches, so "sửa xe 200k" stays a normal entry.
 */
public final class ShortMessageReader {

    private static final String POLITE = "(?: (?:rồi|vậy|nhé|nha|ạ|đi))*";
    private static final VietnamesePattern YES =
            VietnamesePattern.of("(?:đúng|phải|ừ|ừm|uh|ok|oke|okay|có|yes|chuẩn)" + POLITE);
    private static final VietnamesePattern NO =
            VietnamesePattern.of("(?:không|ko|k|sai|no|thôi)(?: (?:phải|đúng|ghi|cần))*" + POLITE);
    private static final VietnamesePattern CANCEL = VietnamesePattern.of(
            "(?:hủy|huỷ|xóa|xoá)(?: (?:giúp|mình|khoản|vừa rồi|vừa ghi|gần nhất|cuối|này|đó))*" + POLITE);
    private static final VietnamesePattern EDIT =
            VietnamesePattern.of("sửa(?: (?:lại|thành|khoản|vừa rồi|còn|là))*(?: (.+))?");
    private static final VietnamesePattern ANSWER_PREFIX =
            VietnamesePattern.of("^(?:(?:đúng|không|ko|sai|phải|là|số)[ ,]+)+");
    private static final VietnamesePattern LINE_NUMBER = VietnamesePattern.of("(?:(?:khoản|số) )*(\\d{1,2})");

    private final String text;
    private final boolean accented;

    private ShortMessageReader(String text, boolean accented) {
        this.text = text;
        this.accented = accented;
    }

    public static ShortMessageReader of(String message) {
        String normalized = VietnameseText.normalize(message);
        String text = VietnameseText.lower(normalized)
                .replaceAll("\\s+", " ")
                .replaceAll("[ .!]+$", "")
                .strip();
        return new ShortMessageReader(text, VietnameseText.hasAccents(normalized));
    }

    public boolean isYes() {
        return YES.matcher(text, accented).matches();
    }

    public boolean isNo() {
        return NO.matcher(text, accented).matches();
    }

    public boolean isCancel() {
        return CANCEL.matcher(text, accented).matches();
    }

    /** True for "sửa 50k", and for "sửa" or "sửa 50" where {@link #editAmount()} is empty. */
    public boolean isEdit() {
        Matcher edit = EDIT.matcher(text, accented);
        return edit.matches() && (edit.group(1) == null || singleAmount(edit.group(1)) != null);
    }

    public Optional<Long> editAmount() {
        Matcher edit = EDIT.matcher(text, accented);
        if (!edit.matches() || edit.group(1) == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(singleAmount(edit.group(1)))
                .filter(amount -> amount.kind() == Kind.EXACT)
                .map(Amount::value);
    }

    /**
     * An answer that is only an amount, such as "50k" or "không, 50k". The question was about
     * thousands, so a plain "50" means 50,000 here.
     */
    public Optional<Long> amount() {
        return Optional.ofNullable(singleAmount(ANSWER_PREFIX.matcher(text, accented).replaceFirst("")))
                .filter(amount -> amount.kind() != Kind.UNCLEAR)
                .map(Amount::value);
    }

    public OptionalInt lineNumber() {
        Matcher line = LINE_NUMBER.matcher(text, accented);
        return line.matches() ? OptionalInt.of(Integer.parseInt(line.group(1))) : OptionalInt.empty();
    }

    /** Null unless the whole text is one amount. */
    private Amount singleAmount(String candidate) {
        List<Amount> amounts = MoneyReader.read(candidate, accented);
        if (amounts.size() != 1) {
            return null;
        }
        Amount amount = amounts.getFirst();
        return amount.start() == 0 && amount.end() == candidate.length() ? amount : null;
    }
}
