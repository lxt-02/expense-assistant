package com.expenseassistant.parser;

import static org.assertj.core.api.Assertions.assertThat;

import com.expenseassistant.category.Category;
import com.expenseassistant.category.DefaultCategories;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class QuestionReaderTests {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 25);
    private static final List<Category> CATEGORIES = DefaultCategories.forUser(1L);

    private final QuestionReader reader = new QuestionReader();

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Tuần này tiêu bao nhiêu?                    | TOTAL 2026-12-21..2026-12-27 EXPENSE
            tuần trước tiêu hết bao nhiêu tiền          | TOTAL 2026-12-14..2026-12-20 EXPENSE
            tuan nay tieu bao nhieu                     | TOTAL 2026-12-21..2026-12-27 EXPENSE
            Tháng 11 đi lại hết bao nhiêu?              | TOTAL 2026-11-01..2026-11-30 EXPENSE Đi lại
            tháng 3/2026 mua sắm bao nhiêu              | TOTAL 2026-03-01..2026-03-31 EXPENSE Mua sắm
            tháng này cà phê hết bao nhiêu tiền rồi nhỉ | TOTAL 2026-12-01..2026-12-31 EXPENSE Ăn uống
            hôm nay mình đã chi bao nhiêu               | TOTAL 2026-12-25..2026-12-25 EXPENSE
            ngày 20/12 chi hết bao nhiêu                | TOTAL 2026-12-20..2026-12-20 EXPENSE
            tổng chi tháng trước                        | TOTAL 2026-11-01..2026-11-30 EXPENSE
            tổng thu chi năm nay                        | TOTAL 2026-01-01..2026-12-31 null
            tháng này lương được bao nhiêu              | TOTAL 2026-12-01..2026-12-31 INCOME Lương
            Tháng này tốn nhất khoản gì?                | TOP_CATEGORY 2026-12-01..2026-12-31 EXPENSE
            tháng trước tiêu nhiều nhất vào việc gì     | TOP_CATEGORY 2026-11-01..2026-11-30 EXPENSE
            Còn bao nhiêu tiền ăn?                      | BUDGET_LEFT 2026-12-01..2026-12-31 EXPENSE Ăn uống
            ngân sách đi lại còn bao nhiêu              | BUDGET_LEFT 2026-12-01..2026-12-31 EXPENSE Đi lại
            """)
    void readsSupportedQuestions(String message, String expected) {
        assertThat(read(message)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Tháng này tiêu nhiều hơn tháng trước không? | 2026-12-01 2026-11-01
            so với tháng trước thì tháng này chi nhiều hơn không | 2026-11-01 2026-12-01
            so sánh tháng 10 với tháng 11               | 2026-10-01 2026-11-01
            tuần này chi ít hơn tuần trước không        | 2026-12-21 2026-12-14
            tháng 11 tiêu nhiều hơn không               | 2026-11-01 2026-10-01
            tuần này tiêu nhiều hơn không               | 2026-12-21 2026-12-14
            tuần trước tiêu nhiều hơn không             | 2026-12-14 2026-12-07
            hôm nay tiêu nhiều hơn không                | 2026-12-25 2026-12-24
            ngày 20/12 tiêu nhiều hơn không             | 2026-12-20 2026-12-19
            năm nay tiêu nhiều hơn không                | 2026-01-01 2025-01-01
            """)
    void readsComparisons(String message, String expected) {
        StatisticsQuestion question = reader.read(message, TODAY, CATEGORIES).orElseThrow();
        assertThat(question.kind()).isEqualTo(StatisticsQuestion.Kind.COMPARISON);
        assertThat(question.period().from() + " " + question.comparedWith().from()).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ăn trưa 45k", "cà phê 45", "hủy", "sửa 50k", "nhận lương 9tr", "ăn trưa 45k?",
            "lãi suất ngân hàng bao nhiêu?", "áo này bao nhiêu", "cho xem tổng chi của Lan", "hôm nay trời đẹp ghê",
            "tổng tiền điện 500k", "mua sổ tổng hợp 30k", "còn nợ Lan 50k", "tháng 13 tiêu bao nhiêu",
            "tháng 10 và tháng 11 tiêu bao nhiêu", "ăn tất niên 200k"})
    void leavesEverythingElseAlone(String message) {
        assertThat(reader.read(message, TODAY, CATEGORIES)).isEmpty();
    }

    private String read(String message) {
        StatisticsQuestion question = reader.read(message, TODAY, CATEGORIES).orElseThrow();
        String category = question.category() == null ? "" : " " + question.category().getName();
        return "%s %s..%s %s%s".formatted(question.kind(), question.period().from(), question.period().to(),
                question.type(), category);
    }
}
