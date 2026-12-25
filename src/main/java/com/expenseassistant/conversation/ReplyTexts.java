package com.expenseassistant.conversation;

import com.expenseassistant.ledger.LedgerEntry;
import com.expenseassistant.parser.ParseResult.NeedsClarification;
import com.expenseassistant.parser.ParsedEntry;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** The Vietnamese texts the bot sends (SRS 10.2). */
final class ReplyTexts {

    static final String LINK_FIRST =
            "Zalo này chưa liên kết với tài khoản nào nên mình chưa ghi được. Bạn đăng nhập trang web và bấm Liên kết Zalo nhé.";
    static final String NOT_UNDERSTOOD =
            "Mình chưa hiểu. Bạn viết ngắn theo mẫu: tên khoản + số tiền, ví dụ: cà phê 30k";
    static final String NOTHING_RECORDED = "Mình không ghi gì cả. Bạn có thể nhắn lại cả tin với số đúng.";
    static final String NOTHING_CHANGED = "Mình giữ nguyên, không sửa gì.";
    static final String NO_OPEN_QUESTION =
            "Hiện mình không chờ câu trả lời nào, có thể câu hỏi đã quá 10 phút. Bạn nhắn lại cả tin nhé, ví dụ: cà phê 30k";
    static final String SEND_AMOUNT = "Bạn nhắn số tiền giúp mình, ví dụ: 45k";
    static final String EDIT_HOW = "Bạn nhắn kèm số tiền mới có đơn vị, ví dụ: sửa 50k";
    static final String NOTHING_TO_CHANGE =
            "Không có khoản nào ghi qua Zalo trong 24 giờ qua. Bạn sửa các khoản cũ trên web nhé.";
    static final String ALREADY_CANCELLED = "Lần ghi gần nhất đã được hủy rồi. Các khoản trước đó bạn sửa trên web nhé.";
    static final String AMOUNT_NOT_ALLOWED = "Số tiền phải từ 1 đ đến 10.000.000.000 đ. Bạn nhắn lại nhé.";

    private static final int MAX_LENGTH = 2000;
    private static final DateTimeFormatter DAY_AND_MONTH = DateTimeFormatter.ofPattern("dd/MM");

    private ReplyTexts() {
    }

    static String recorded(List<LedgerEntry> entries) {
        if (entries.size() == 1) {
            return "Đã ghi: %s. Nhắn “hủy” nếu sai.".formatted(line(entries.getFirst()));
        }
        return shorten("Đã ghi %d khoản:\n%s\nNhắn “hủy” nếu sai.".formatted(entries.size(), numbered(entries)),
                "Đã ghi %d khoản. Bạn xem chi tiết trên web, hoặc nhắn “hủy” nếu sai.".formatted(entries.size()));
    }

    static String cancelled(List<LedgerEntry> entries) {
        if (entries.size() == 1) {
            return "Đã hủy: %s.".formatted(line(entries.getFirst()));
        }
        return shorten("Đã hủy %d khoản:\n%s".formatted(entries.size(), numbered(entries)),
                "Đã hủy %d khoản.".formatted(entries.size()));
    }

    static String amountChanged(LedgerEntry entry) {
        return "Đã sửa %s thành %s.".formatted(entry.getDescription(), money(entry.getAmount()));
    }

    static String changedOnWeb(List<LedgerEntry> entries) {
        return shorten("Bạn đã sửa trên web nên mình giữ nguyên. Hiện tại là:\n%s\nMuốn đổi tiếp thì bạn sửa trên web nhé."
                        .formatted(numbered(entries)),
                "Bạn đã sửa trên web nên mình giữ nguyên. Muốn đổi tiếp thì bạn sửa trên web nhé.");
    }

    static String askWhichEntry(List<LedgerEntry> entries, long amount) {
        return shorten("Bạn muốn sửa khoản số mấy thành %s?\n%s".formatted(money(amount), numbered(entries)),
                "Bạn muốn sửa khoản số mấy thành %s? Danh sách có trên web.".formatted(money(amount)));
    }

    static String confirmLargeEntries(List<ParsedEntry> entries) {
        String list = entries.stream()
                .map(entry -> entry.description() + " " + money(entry.amount()))
                .collect(Collectors.joining(", "));
        return shorten("Bạn muốn ghi %s? Trả lời: đúng hoặc không.".formatted(list),
                "Bạn muốn ghi %d khoản từ 10.000.000 đ? Trả lời: đúng hoặc không.".formatted(entries.size()));
    }

    static String confirmLargeEdit(LedgerEntry entry, long amount) {
        return "Bạn muốn sửa %s thành %s? Trả lời: đúng hoặc không.".formatted(entry.getDescription(), money(amount));
    }

    static String clarify(NeedsClarification clarification) {
        String description = clarification.description().isEmpty() ? "khoản này" : clarification.description();
        return switch (clarification.reason()) {
            case AMBIGUOUS_AMOUNT -> clarification.suggestedAmount() == null
                    ? "%s là bao nhiêu tiền? Trả lời số tiền có đơn vị, ví dụ: 45k".formatted(description)
                    : "%s là %s phải không? Trả lời: đúng, hoặc nhắn số khác."
                            .formatted(description, money(clarification.suggestedAmount()));
            case INVALID_AMOUNT ->
                    "Số tiền của %s phải từ 1 đ đến 10.000.000.000 đ. Bạn nhắn lại nhé.".formatted(description);
            case INVALID_DATE ->
                    "Ngày của %s chưa đúng. Mình chỉ ghi được ngày có thật, trong vòng 1 năm và không ở tương lai."
                            .formatted(description);
        };
    }

    /** Uses the line numbers of the entries, so an answer such as "2" always means the same entry. */
    private static String numbered(List<LedgerEntry> entries) {
        return entries.stream()
                .map(entry -> entry.getLineNo() + ". " + line(entry))
                .collect(Collectors.joining("\n"));
    }

    private static String line(LedgerEntry entry) {
        return "%s %s (%s, %s)".formatted(
                entry.getDescription(),
                money(entry.getAmount()),
                entry.getCategory().getName(),
                DAY_AND_MONTH.format(entry.getEntryDate()));
    }

    private static String shorten(String text, String shortText) {
        return text.length() <= MAX_LENGTH ? text : shortText;
    }

    /** 45000 becomes "45.000 đ". */
    private static String money(long amount) {
        return new DecimalFormat("#,##0", DecimalFormatSymbols.getInstance(Locale.GERMANY)).format(amount) + " đ";
    }
}
