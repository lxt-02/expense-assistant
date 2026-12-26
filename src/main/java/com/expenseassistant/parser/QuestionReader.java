package com.expenseassistant.parser;

import com.expenseassistant.category.Category;
import com.expenseassistant.category.EntryType;
import com.expenseassistant.parser.StatisticsQuestion.Kind;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import org.springframework.stereotype.Component;

/**
 * Reads questions such as "tháng này ăn uống hết bao nhiêu" without AI. Every word must be
 * known; otherwise the bot could answer something that was not asked.
 */
@Component
public class QuestionReader {

    private static final String START = "(?<!\\p{L})(?:";
    private static final String END = ")(?!\\p{L})";

    private static final VietnamesePattern QUESTION = VietnamesePattern.of("\\?|" + START + "bao nhiêu" + END);
    private static final VietnamesePattern COMPARISON =
            words("so sánh|so với|nhiều hơn|ít hơn|cao hơn|thấp hơn|tốn hơn");
    private static final VietnamesePattern BUDGET = words("ngân sách|còn lại|còn được|còn");
    private static final VietnamesePattern TOP = words("nhất");
    private static final VietnamesePattern TOTAL = words("bao nhiêu|hết mấy|mấy tiền|tổng cộng|tổng|thống kê");
    private static final VietnamesePattern INCOME = words("thu nhập|kiếm được|thu được|nhận được|thu");
    private static final VietnamesePattern EXPENSE = words("chi tiêu|tiêu|chi|xài|tốn");
    private static final VietnamesePattern FILLER = words(
            "bao nhiêu|mấy|khoản|gì|nào|tôi|mình|tớ|em|anh|chị|bot|ơi|đã|vừa|đang|bị|hết|mất|dùng|tiền|cho|vào"
                    + "|việc|là|của|thì|có|không|ko|vậy|thế|nhỉ|ạ|nhé|danh mục|mục|trong|rồi|được|với|và|để|cả|tất cả"
                    + "|cái|đi|hơn|xem|giúp|từ|nhiều|ít|cao|lớn|lại|nữa|số|mỗi|phải|hay|chưa");

    /** Every name of a period; group 1 and 2 are the month and the year of "tháng 11/2026". */
    private static final List<Named> PERIODS = List.of(
            new Named(words("hôm nay|bữa nay"), Period::today),
            new Named(words("hôm qua|bữa qua"), Period::yesterday),
            new Named(words("tuần này|tuần nay"), Period::thisWeek),
            new Named(words("tuần trước|tuần rồi|tuần qua"), Period::lastWeek),
            new Named(words("tháng này|tháng nay"), Period::thisMonth),
            new Named(words("tháng trước|tháng rồi|tháng qua"), Period::lastMonth),
            new Named(words("năm nay|năm này"), Period::thisYear));
    private static final VietnamesePattern MONTH = VietnamesePattern.of(
            "(?<!\\p{L})tháng (0?[1-9]|1[0-2])(?:(?:/| năm )(20\\d{2}))?(?![\\p{L}\\p{N}/])");

    private record Named(VietnamesePattern pattern, Function<LocalDate, Period> period) {
    }

    /** True for anything that is asked, even if {@link #read} does not understand it. */
    public boolean isQuestion(String message) {
        String text = VietnameseText.normalize(message);
        return QUESTION.matcher(VietnameseText.lower(text), VietnameseText.hasAccents(text)).find();
    }

    /** Empty when the message is not a question or contains an unknown word. */
    public Optional<StatisticsQuestion> read(String message, LocalDate today, List<Category> categories) {
        String normalized = VietnameseText.normalize(message);
        boolean accented = VietnameseText.hasAccents(normalized);
        Words words = new Words(VietnameseText.lower(normalized).replaceAll("[?!,.:]+(?=\\s|$)", " ")
                .replaceAll("\\s+", " ").strip(), accented);

        List<Period> periods = readPeriods(words, today);
        Kind kind = words.take(COMPARISON) ? Kind.COMPARISON
                : words.take(TOP) ? Kind.TOP_CATEGORY
                : words.take(BUDGET) ? Kind.BUDGET_LEFT
                : words.take(TOTAL) ? Kind.TOTAL
                : null;
        if (kind == null || periods.size() > (kind == Kind.COMPARISON ? 2 : 1)) {
            return Optional.empty();
        }
        Category category = takeCategory(words, categories);
        words.take(TOTAL);
        boolean income = words.take(INCOME);
        boolean expense = words.take(EXPENSE);
        words.take(FILLER);
        if (!words.isEmpty()) {
            return Optional.empty();
        }

        EntryType type = income && expense ? null : income ? EntryType.INCOME : EntryType.EXPENSE;
        boolean onlyForExpenses = kind == Kind.TOP_CATEGORY || kind == Kind.BUDGET_LEFT;
        boolean asksAboutIncome = category == null ? type != EntryType.EXPENSE : category.getType() == EntryType.INCOME;
        if (onlyForExpenses && (asksAboutIncome || kind == Kind.TOP_CATEGORY && category != null)
                || kind == Kind.COMPARISON && category == null && type == null) {
            return Optional.empty();
        }
        return Optional.of(StatisticsQuestion.of(kind,
                periods.isEmpty() ? null : periods.getFirst(),
                periods.size() < 2 ? null : periods.get(1),
                category, type, today));
    }

    /** In the order of the text. */
    private static List<Period> readPeriods(Words words, LocalDate today) {
        Map<Integer, Period> found = new TreeMap<>();
        for (Named named : PERIODS) {
            words.takeAll(named.pattern()).forEach(match -> found.put(match.start(), named.period().apply(today)));
        }
        words.takeAll(MONTH).forEach(match -> {
            int month = Integer.parseInt(match.group(1));
            found.put(match.start(), match.group(2) == null
                    ? Period.monthNumber(month, today)
                    : Period.month(YearMonth.of(Integer.parseInt(match.group(2)), month)));
        });
        for (var date : DateReader.read(words.text(), words.accented, today)) {
            if (date.date() != null) {
                words.remove(date.start(), date.end());
                found.put(date.start(), Period.day(
                        "ngày %d/%d".formatted(date.date().getDayOfMonth(), date.date().getMonthValue()), date.date()));
            }
        }
        return List.copyOf(found.values());
    }

    /** The category with the longest matching name or keyword. */
    private static Category takeCategory(Words words, List<Category> categories) {
        Category best = null;
        String bestWord = "";
        for (Category category : categories) {
            List<String> names = new ArrayList<>(List.of(category.getName()));
            if (!category.isFallback()) {
                names.addAll(category.getKeywords());
            }
            for (String name : names) {
                String word = VietnameseText.lower(VietnameseText.normalize(name));
                if (!words.accented) {
                    word = VietnameseText.removeAccents(word);
                }
                if (word.length() > bestWord.length() && words.indexOf(word) >= 0) {
                    best = category;
                    bestWord = word;
                }
            }
        }
        if (best != null) {
            int start = words.indexOf(bestWord);
            words.remove(start, start + bestWord.length());
        }
        return best;
    }

    private static VietnamesePattern words(String alternatives) {
        return VietnamesePattern.of(START + alternatives + END);
    }

    /** The words that have not been understood yet. Removed ones become spaces, so positions stay valid. */
    private static final class Words {

        private final StringBuilder text;
        private final boolean accented;

        private Words(String text, boolean accented) {
            this.text = new StringBuilder(text);
            this.accented = accented;
        }

        private String text() {
            return text.toString();
        }

        private boolean take(VietnamesePattern pattern) {
            return !takeAll(pattern).isEmpty();
        }

        private List<MatchResult> takeAll(VietnamesePattern pattern) {
            Matcher matcher = pattern.matcher(text(), accented);
            List<MatchResult> matches = matcher.results().toList();
            matches.forEach(match -> remove(match.start(), match.end()));
            return matches;
        }

        private void remove(int start, int end) {
            text.replace(start, end, " ".repeat(end - start));
        }

        private int indexOf(String word) {
            return CategoryMatcher.lastWordIndex(text(), word);
        }

        private boolean isEmpty() {
            return text().isBlank();
        }
    }
}
