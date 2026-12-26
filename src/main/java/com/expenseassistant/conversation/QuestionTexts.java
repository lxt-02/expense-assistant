package com.expenseassistant.conversation;

import static com.expenseassistant.common.Money.format;

import com.expenseassistant.budget.Budget;
import com.expenseassistant.category.Category;
import com.expenseassistant.category.EntryType;
import com.expenseassistant.parser.Period;
import com.expenseassistant.parser.StatisticsQuestion;
import com.expenseassistant.statistics.Statistics.CategoryTotal;
import com.expenseassistant.statistics.Statistics.Summary;
import java.util.List;

/** Fixed Vietnamese answers to questions about the ledger. */
final class QuestionTexts {

    static final String SUPPORTED_QUESTIONS = """
            Mình trả lời được những câu như:
            - Tuần này tiêu bao nhiêu?
            - Tháng 11 đi lại hết bao nhiêu?
            - Tháng này tốn nhất khoản gì?
            - Tháng này tiêu nhiều hơn tháng trước không?
            - Còn bao nhiêu tiền ăn?""";

    private QuestionTexts() {
    }

    static String total(StatisticsQuestion question, Summary total) {
        String period = capitalize(question.period().name());
        if (question.type() == null) {
            return "%s bạn đã chi %s và thu %s, gồm %d khoản."
                    .formatted(period, format(total.expense()), format(total.income()), total.count());
        }
        String category = question.category() == null ? "" : " (%s)".formatted(question.category().getName());
        return "%s bạn đã %s %s%s, gồm %d khoản.".formatted(
                period, verb(question), format(amount(question, total)), category, total.count());
    }

    static String topCategory(Period period, List<CategoryTotal> totals) {
        CategoryTotal top = totals.getFirst();
        long sum = totals.stream().mapToLong(CategoryTotal::amount).sum();
        return "%s tốn nhất là %s: %s, chiếm %d%% tổng chi."
                .formatted(capitalize(period.name()), top.categoryName(), format(top.amount()),
                        Math.round(top.amount() * 100.0 / sum));
    }

    static String comparison(StatisticsQuestion question, Summary first, Summary second) {
        long amount = amount(question, first);
        long other = amount(question, second);
        String category = question.category() == null ? "" : " (%s)".formatted(question.category().getName());
        String start = "%s bạn đã %s %s%s, ".formatted(
                capitalize(question.period().name()), verb(question), format(amount), category);
        String otherName = question.comparedWith().name();
        if (amount == other) {
            return start + "bằng %s.".formatted(otherName);
        }
        return start + "%s hơn %s %s (%s: %s).".formatted(amount > other ? "nhiều" : "ít",
                otherName, format(Math.abs(amount - other)), otherName, format(other));
    }

    static String budgetLeft(Budget budget) {
        String name = budget.categoryName() == null ? "Tổng chi" : budget.categoryName();
        String spent = "đã chi %s trên %s".formatted(format(budget.spent()), format(budget.amount()));
        return budget.remaining() >= 0
                ? "%s còn %s trong ngân sách tháng này (%s).".formatted(name, format(budget.remaining()), spent)
                : "%s đã vượt ngân sách tháng này %s (%s).".formatted(name, format(-budget.remaining()), spent);
    }

    static String noBudget(Category category) {
        return "Bạn chưa đặt ngân sách cho %s. Bạn đặt trên web nhé."
                .formatted(category == null ? "tổng chi" : category.getName());
    }

    static String noEntries(StatisticsQuestion question) {
        return "Chưa có khoản nào%s trong %s.".formatted(inCategory(question), question.period().name());
    }

    static String noEntriesInBoth(StatisticsQuestion question) {
        return "Chưa có khoản nào%s trong %s và %s."
                .formatted(inCategory(question), question.period().name(), question.comparedWith().name());
    }

    private static String inCategory(StatisticsQuestion question) {
        if (question.category() != null) {
            return " (%s)".formatted(question.category().getName());
        }
        return question.type() == null ? "" : question.type() == EntryType.EXPENSE ? " chi" : " thu";
    }

    private static String verb(StatisticsQuestion question) {
        return question.type() == EntryType.INCOME ? "thu" : "chi";
    }

    private static long amount(StatisticsQuestion question, Summary summary) {
        return question.type() == EntryType.INCOME ? summary.income() : summary.expense();
    }

    private static String capitalize(String text) {
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
