package com.expenseassistant.ai;

import com.expenseassistant.ai.AiAnswer.Entry;
import com.expenseassistant.category.Category;
import com.expenseassistant.category.EntryType;
import com.expenseassistant.ledger.LedgerRules;
import com.expenseassistant.parser.AmountEvidence;
import com.expenseassistant.parser.ParseResult;
import com.expenseassistant.parser.ParseResult.NeedsClarification;
import com.expenseassistant.parser.ParseResult.Reason;
import com.expenseassistant.parser.ParseResult.Understood;
import com.expenseassistant.parser.ParsedEntry;
import com.expenseassistant.parser.Period;
import com.expenseassistant.parser.Reading;
import com.expenseassistant.parser.StatisticsQuestion;
import com.expenseassistant.parser.StatisticsQuestion.Kind;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Checks every field again, because the AI can be wrong or be talked into something (AI-02, AI-03). */
@Component
class AiAnswerChecker {

    private static final int MAX_ENTRIES = 20;
    private static final int MAX_CLARIFICATION_LENGTH = 200;
    /** The bot never repeats a number or an address that the AI made up. */
    private static final Pattern NOT_ALLOWED_IN_TEXT = Pattern.compile("\\d|https?:|www\\.|@|\\n");

    /** @throws IllegalArgumentException when the answer does not have the agreed structure */
    Reading check(AiAnswer answer, String message, LocalDate today, List<Category> categories) {
        if (answer.intent() == null) {
            throw new IllegalArgumentException("No intent");
        }
        return switch (answer.intent()) {
            case RECORD -> new Reading.Entries(checkEntries(answer.entries(), message, today, categories));
            case QUESTION -> checkQuestion(answer.question(), today, categories);
            case CLARIFY -> checkClarification(answer.clarification());
            case UNRELATED -> new Reading.Unrelated();
        };
    }

    private ParseResult checkEntries(
            List<Entry> answered, String message, LocalDate today, List<Category> categories) {
        if (answered == null || answered.isEmpty() || answered.size() > MAX_ENTRIES) {
            throw new IllegalArgumentException("No entries");
        }
        Map<Long, Integer> written = AmountEvidence.find(message);
        List<ParsedEntry> entries = new ArrayList<>();
        for (Entry entry : answered) {
            if (entry == null || !StringUtils.hasText(entry.description())) {
                throw new IllegalArgumentException("No description");
            }
            String description = describe(entry.description());
            LocalDate date = parseDate(entry.date());
            if (!LedgerRules.isDateAllowed(date, today)) {
                return new NeedsClarification(Reason.INVALID_DATE, description);
            }
            // Every place in the message can pay for one entry only
            if (entry.amount() == null || written.merge(entry.amount(), -1, Integer::sum) < 0) {
                return answered.size() == 1
                        ? NeedsClarification.askForAmount(description, date)
                        : new NeedsClarification(Reason.UNSURE_AMOUNT, description);
            }
            if (!LedgerRules.isAmountAllowed(entry.amount())) {
                return new NeedsClarification(Reason.INVALID_AMOUNT, description);
            }
            // Not sure about the category: the user can correct it later
            Category category = findCategory(entry.category(), categories).orElseGet(() -> fallback(categories));
            entries.add(new ParsedEntry(category, entry.amount(), description, date));
        }
        return new Understood(List.copyOf(entries));
    }

    private Reading checkQuestion(AiAnswer.Question question, LocalDate today, List<Category> categories) {
        if (question == null) {
            throw new IllegalArgumentException("No question");
        }
        Kind kind = Kind.valueOf(String.valueOf(question.kind()));
        Optional<Category> category = findCategory(question.category(), categories);
        if (StringUtils.hasText(question.category()) && category.isEmpty()) {
            return new Reading.UnsupportedQuestion();
        }
        EntryType type = "INCOME".equals(question.type()) ? EntryType.INCOME : EntryType.EXPENSE;
        boolean income = category.map(Category::getType).orElse(type) == EntryType.INCOME;
        if (income && (kind == Kind.TOP_CATEGORY || kind == Kind.BUDGET_LEFT)) {
            return new Reading.UnsupportedQuestion();
        }
        return new Reading.Question(StatisticsQuestion.of(kind, parsePeriod(question.period(), today),
                parsePeriod(question.comparedWith(), today),
                kind == Kind.TOP_CATEGORY ? null : category.orElse(null), type, today));
    }

    private Reading checkClarification(String text) {
        if (!StringUtils.hasText(text) || text.length() > MAX_CLARIFICATION_LENGTH
                || NOT_ALLOWED_IN_TEXT.matcher(text.strip()).find()) {
            return new Reading.NotUnderstood();
        }
        return new Reading.Unclear(text.strip());
    }

    private static Period parsePeriod(String name, LocalDate today) {
        if (name == null) {
            return null;
        }
        return switch (name) {
            case "TODAY" -> Period.today(today);
            case "YESTERDAY" -> Period.yesterday(today);
            case "THIS_WEEK" -> Period.thisWeek(today);
            case "LAST_WEEK" -> Period.lastWeek(today);
            case "THIS_MONTH" -> Period.thisMonth(today);
            case "LAST_MONTH" -> Period.lastMonth(today);
            case "THIS_YEAR" -> Period.thisYear(today);
            default -> parseMonth(name);
        };
    }

    private static Period parseMonth(String month) {
        try {
            return Period.month(YearMonth.parse(month));
        } catch (DateTimeException exception) {
            throw new IllegalArgumentException("Unknown period");
        }
    }

    private static LocalDate parseDate(String date) {
        try {
            return LocalDate.parse(String.valueOf(date));
        } catch (DateTimeException exception) {
            throw new IllegalArgumentException("Bad date");
        }
    }

    private static Optional<Category> findCategory(String name, List<Category> categories) {
        return categories.stream()
                .filter(category -> name != null && category.getName().equalsIgnoreCase(name.strip()))
                .findFirst();
    }

    private static Category fallback(List<Category> categories) {
        return categories.stream()
                .filter(category -> category.isFallback() && category.getType() == EntryType.EXPENSE)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("User has no fallback expense category"));
    }

    private static String describe(String text) {
        String description = text.replaceAll("\\s+", " ").strip();
        if (description.length() > LedgerRules.MAX_DESCRIPTION_LENGTH) {
            description = description.substring(0, LedgerRules.MAX_DESCRIPTION_LENGTH).strip();
        }
        return Character.toUpperCase(description.charAt(0)) + description.substring(1);
    }
}
