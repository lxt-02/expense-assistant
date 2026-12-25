package com.expenseassistant.conversation;

import com.expenseassistant.parser.ParseResult.NeedsClarification;
import com.expenseassistant.parser.ParsedEntry;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** The Vietnamese texts the bot sends (SRS 10.2). */
final class ReplyTexts {

    static final String LINK_FIRST =
            "Zalo này chưa liên kết với tài khoản nào nên mình chưa ghi được. Bạn đăng nhập trang web và bấm Liên kết Zalo nhé.";
    static final String NOT_UNDERSTOOD =
            "Mình chưa hiểu. Bạn viết ngắn theo mẫu: tên khoản + số tiền, ví dụ: cà phê 30k";

    private static final int MAX_LENGTH = 2000;
    private static final DateTimeFormatter DAY_AND_MONTH = DateTimeFormatter.ofPattern("dd/MM");

    private ReplyTexts() {
    }

    static String recorded(List<ParsedEntry> entries) {
        if (entries.size() == 1) {
            return "Đã ghi: " + line(entries.getFirst());
        }
        StringBuilder text = new StringBuilder("Đã ghi %d khoản:".formatted(entries.size()));
        for (int i = 0; i < entries.size(); i++) {
            text.append("\n%d. %s".formatted(i + 1, line(entries.get(i))));
        }
        return text.length() <= MAX_LENGTH
                ? text.toString()
                : "Đã ghi %d khoản. Bạn xem chi tiết trên web nhé.".formatted(entries.size());
    }

    static String tooLarge(ParsedEntry entry) {
        return "Mình chưa ghi khoản nào vì %s là %s. Khoản từ 10.000.000 đ bạn thêm trên web nhé."
                .formatted(entry.description(), money(entry.amount()));
    }

    static String clarify(NeedsClarification clarification) {
        String description = clarification.description().isEmpty() ? "khoản này" : clarification.description();
        return switch (clarification.reason()) {
            case AMBIGUOUS_AMOUNT -> clarification.suggestedAmount() == null
                    ? "Mình chưa rõ số tiền của %s. Bạn nhắn lại cả tin, ví dụ: cà phê 30k".formatted(description)
                    : "%s là %s phải không? Bạn nhắn lại cả tin với số tiền đầy đủ, ví dụ: cà phê 30k"
                            .formatted(description, money(clarification.suggestedAmount()));
            case INVALID_AMOUNT ->
                    "Số tiền của %s phải từ 1 đ đến 10.000.000.000 đ. Bạn nhắn lại nhé.".formatted(description);
            case INVALID_DATE ->
                    "Ngày của %s chưa đúng. Mình chỉ ghi được ngày có thật, trong vòng 1 năm và không ở tương lai."
                            .formatted(description);
        };
    }

    private static String line(ParsedEntry entry) {
        return "%s %s (%s, %s)".formatted(
                entry.description(),
                money(entry.amount()),
                entry.category().getName(),
                DAY_AND_MONTH.format(entry.date()));
    }

    /** 45000 becomes "45.000 đ". */
    private static String money(long amount) {
        return new DecimalFormat("#,##0", DecimalFormatSymbols.getInstance(Locale.GERMANY)).format(amount) + " đ";
    }
}
