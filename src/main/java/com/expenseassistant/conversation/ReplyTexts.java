package com.expenseassistant.conversation;

import static com.expenseassistant.common.Money.format;

import com.expenseassistant.budget.Budget;
import com.expenseassistant.budget.BudgetService;
import com.expenseassistant.ledger.LedgerEntry;
import com.expenseassistant.parser.ParseResult.NeedsClarification;
import com.expenseassistant.parser.ParsedEntry;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Collectors;

/** The Vietnamese texts the bot sends (SRS 10.2). */
final class ReplyTexts {

    static final String LINK_FIRST =
            "Zalo này chưa liên kết với tài khoản nào nên mình chưa ghi được. Bạn đăng nhập trang web và bấm Liên kết Zalo nhé.";
    static final String LINKED = "Đã liên kết. Bạn nhắn thử: ăn trưa 45k";
    static final String WRONG_CODE = "Mã không đúng hoặc đã hết hạn. Bạn lấy mã mới trên web nhé.";
    static final String TOO_MANY_CODES = "Bạn đã nhập sai mã nhiều lần. Bạn chờ 15 phút rồi thử lại nhé.";
    static final String TRIAL_FULL = "Đợt dùng thử đã đủ người nên mình chưa liên kết được.";
    static final String ALREADY_LINKED =
            "Zalo này đã liên kết với một tài khoản rồi. Bạn vào web hủy liên kết cũ trước, rồi gửi lại mã nhé.";
    static final String NOT_UNDERSTOOD =
            "Mình chưa hiểu. Bạn viết ngắn theo mẫu: tên khoản + số tiền, ví dụ: cà phê 30k";
    static final String UNRELATED =
            "Mình chỉ ghi sổ chi tiêu. Ví dụ: đổ xăng 70k, hoặc: tuần này tiêu bao nhiêu?";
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
        return "Đã sửa %s thành %s.".formatted(entry.getDescription(), format(entry.getAmount()));
    }

    static String changedOnWeb(List<LedgerEntry> entries) {
        return shorten("Bạn đã sửa trên web nên mình giữ nguyên. Hiện tại là:\n%s\nMuốn đổi tiếp thì bạn sửa trên web nhé."
                        .formatted(numbered(entries)),
                "Bạn đã sửa trên web nên mình giữ nguyên. Muốn đổi tiếp thì bạn sửa trên web nhé.");
    }

    static String askWhichEntry(List<LedgerEntry> entries, long amount) {
        return shorten("Bạn muốn sửa khoản số mấy thành %s?\n%s".formatted(format(amount), numbered(entries)),
                "Bạn muốn sửa khoản số mấy thành %s? Danh sách có trên web.".formatted(format(amount)));
    }

    static String confirmLargeEntries(List<ParsedEntry> entries) {
        String list = entries.stream()
                .map(entry -> entry.description() + " " + format(entry.amount()))
                .collect(Collectors.joining(", "));
        return shorten("Bạn muốn ghi %s? Trả lời: đúng hoặc không.".formatted(list),
                "Bạn muốn ghi %d khoản từ 10.000.000 đ? Trả lời: đúng hoặc không.".formatted(entries.size()));
    }

    static String confirmLargeEdit(LedgerEntry entry, long amount) {
        return "Bạn muốn sửa %s thành %s? Trả lời: đúng hoặc không.".formatted(entry.getDescription(), format(amount));
    }

    static String clarify(NeedsClarification clarification) {
        String description = clarification.description().isEmpty() ? "khoản này" : clarification.description();
        return switch (clarification.reason()) {
            case AMBIGUOUS_AMOUNT -> clarification.suggestedAmount() == null
                    ? "%s là bao nhiêu tiền? Trả lời số tiền có đơn vị, ví dụ: 45k".formatted(description)
                    : "%s là %s phải không? Trả lời: đúng, hoặc nhắn số khác."
                            .formatted(description, format(clarification.suggestedAmount()));
            case UNSURE_AMOUNT ->
                    "Mình chưa chắc số tiền của %s. Bạn nhắn lại cả tin với số tiền rõ hơn nhé, ví dụ: 45k"
                            .formatted(description);
            case INVALID_AMOUNT ->
                    "Số tiền của %s phải từ 1 đ đến 10.000.000.000 đ. Bạn nhắn lại nhé.".formatted(description);
            case INVALID_DATE ->
                    "Ngày của %s chưa đúng. Mình chỉ ghi được ngày có thật, trong vòng 1 năm và không ở tương lai."
                            .formatted(description);
        };
    }

    /** A warning is part of the reply, because every message has at most one reply (BR-11). */
    static String withAlerts(String reply, List<BudgetService.Alert> alerts) {
        StringBuilder text = new StringBuilder(reply);
        for (BudgetService.Alert alert : alerts) {
            String line = "\n" + alert(alert);
            if (text.length() + line.length() <= MAX_LENGTH) {
                text.append(line);
            }
        }
        return text.toString();
    }

    private static String alert(BudgetService.Alert alert) {
        Budget budget = alert.budget();
        String name = budget.categoryName() == null ? "Tổng chi" : budget.categoryName();
        if (budget.remaining() > 0) {
            return "%s đã dùng %d%% ngân sách tháng này, còn %s."
                    .formatted(name, budget.percent(), format(budget.remaining()));
        }
        return budget.remaining() == 0
                ? "%s đã dùng hết ngân sách tháng này.".formatted(name)
                : "%s đã vượt ngân sách tháng này %s.".formatted(name, format(-budget.remaining()));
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
                format(entry.getAmount()),
                entry.getCategory().getName(),
                DAY_AND_MONTH.format(entry.getEntryDate()));
    }

    private static String shorten(String text, String shortText) {
        return text.length() <= MAX_LENGTH ? text : shortText;
    }
}
