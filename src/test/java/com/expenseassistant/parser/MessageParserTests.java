package com.expenseassistant.parser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.type;

import com.expenseassistant.category.Category;
import com.expenseassistant.category.DefaultCategories;
import com.expenseassistant.parser.ParseResult.NeedsClarification;
import com.expenseassistant.parser.ParseResult.NotUnderstood;
import com.expenseassistant.parser.ParseResult.Reason;
import com.expenseassistant.parser.ParseResult.Understood;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class MessageParserTests {

    /** A Friday, as in the examples of the SRS. */
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 25);

    private final MessageParser parser = new MessageParser();
    private final List<Category> categories = DefaultCategories.forUser(1L);

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ăn trưa 45k            | 45000",
            "ăn trưa 45K            | 45000",
            "ăn trưa 45 nghìn       | 45000",
            "ăn trưa 45 ngàn        | 45000",
            "ăn trưa 45.000         | 45000",
            "ăn trưa 45,000         | 45000",
            "ăn trưa 45.000đ        | 45000",
            "ăn trưa 45.000 đồng    | 45000",
            "ăn trưa 45000          | 45000",
            "ăn trưa 45k đồng       | 45000",
            "gửi xe 500đ            | 500",
            "ăn trưa 45k5           | 45500",
            "kẹo 1,5k               | 1500",
            "mua giày 1tr           | 1000000",
            "mua giày 1tr2          | 1200000",
            "mua giày 1tr25         | 1250000",
            "mua giày 1tr250        | 1250000",
            "mua giày 1tr250k       | 1250000",
            "mua giày 1 triệu 250 nghìn | 1250000",
            "mua giày 1.5tr         | 1500000",
            "mua giày 1,5 triệu     | 1500000",
            "mua xe 2 triệu rưỡi    | 2500000",
            "mua xe 2tr rưỡi        | 2500000",
            "mua nhà 1 tỷ 2 trệt    | -1",
            "mua nhà 2 tỷ           | 2000000000",
            "mua nhà 1 tỷ rưỡi      | 1500000000",
            "mua nhà 10 tỷ          | 10000000000",
            "mua 2 ti vi 5tr        | 5000000",
            "mua 2 cốc trà 60k      | 60000",
            "7up 10k                | 10000",
            "1.200.000 tiền giày    | 1200000",
    })
    void readsAmount(String message, long amount) {
        if (amount < 0) {
            assertThat(parse(message)).isInstanceOf(NeedsClarification.class);
            return;
        }
        assertThat(single(message).amount()).isEqualTo(amount);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "an trua 45k            | 45000",
            "mua giay 1tr2          | 1200000",
            "mua xe 2 trieu ruoi    | 2500000",
            "an trua 45 nghin       | 45000",
            "mua 2 ti vi 5tr        | 5000000",
    })
    void readsAmountWithoutAccents(String message, long amount) {
        assertThat(single(message).amount()).isEqualTo(amount);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ăn tối 120k                 | 2026-12-25",
            "hôm nay ăn tối 120k         | 2026-12-25",
            "hôm qua ăn tối 120k         | 2026-12-24",
            "Hôm qua ăn tối 120k         | 2026-12-24",
            "ăn tối 120k hôm qua         | 2026-12-24",
            "tối qua ăn phở 120k         | 2026-12-24",
            "hôm kia ăn tối 120k         | 2026-12-23",
            "hom qua an toi 120k         | 2026-12-24",
            "20/12 ăn tối 120k           | 2026-12-20",
            "ngày 20/12 ăn tối 120k      | 2026-12-20",
            "25/12 ăn tối 120k           | 2026-12-25",
            "26/12 ăn tối 120k           | 2025-12-26",
            "ăn tối 120k 20/12/2026      | 2026-12-20",
            "ăn tối 120k 20/12/26        | 2026-12-20",
    })
    void readsDate(String message, LocalDate date) {
        ParsedEntry entry = single(message);
        assertThat(entry.date()).isEqualTo(date);
        assertThat(entry.amount()).isEqualTo(120000);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ăn trưa 45k              | Ăn trưa        | Ăn uống  | EXPENSE",
            "hôm qua ăn trưa hết 45k  | Ăn trưa        | Ăn uống  | EXPENSE",
            "45k ăn trưa              | Ăn trưa        | Ăn uống  | EXPENSE",
            "mua cà phê 30k           | Mua cà phê     | Ăn uống  | EXPENSE",
            "đổ xăng 70k              | Đổ xăng        | Đi lại   | EXPENSE",
            "do xang 70k              | Do xang        | Đi lại   | EXPENSE",
            "sửa xe 200k              | Sửa xe         | Đi lại   | EXPENSE",
            "mua giày 1tr2            | Mua giày       | Mua sắm  | EXPENSE",
            "tiền điện 500k           | Tiền điện      | Hóa đơn  | EXPENSE",
            "tiền nhà tháng 12 3tr    | Tiền nhà tháng 12 | Hóa đơn | EXPENSE",
            "quà sinh nhật 300k       | Quà sinh nhật  | Khác     | EXPENSE",
            "nhận lương 9tr           | Nhận lương     | Lương    | INCOME",
            "trả lương nhân viên 5tr  | Trả lương nhân viên | Khác | EXPENSE",
            "nhận 500k từ mẹ          | Nhận từ mẹ     | Thu khác | INCOME",
    })
    void readsDescriptionAndCategory(String message, String description, String category, String type) {
        ParsedEntry entry = single(message);
        assertThat(entry.description()).isEqualTo(description);
        assertThat(entry.category().getName()).isEqualTo(category);
        assertThat(entry.category().getType()).hasToString(type);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "ăn trưa 45k, đổ xăng 70k",
            "ăn trưa 45k,đổ xăng 70k",
            "ăn trưa 45k; đổ xăng 70k",
            "ăn trưa 45k\nđổ xăng 70k",
            "ăn trưa 45k + đổ xăng 70k",
            "ăn trưa 45k đổ xăng 70k",
            "ăn trưa 45k và đổ xăng 70k",
            "45k ăn trưa 70k đổ xăng",
    })
    void readsSeveralEntries(String message) {
        List<ParsedEntry> entries = entries(message);
        assertThat(entries).extracting(ParsedEntry::description).containsExactly("Ăn trưa", "Đổ xăng");
        assertThat(entries).extracting(ParsedEntry::amount).containsExactly(45000L, 70000L);
        assertThat(entries).extracting(ParsedEntry::date).containsOnly(TODAY);
    }

    @Test
    void appliesDateToEntriesOfTheSameMessage() {
        LocalDate yesterday = TODAY.minusDays(1);
        assertThat(entries("hôm qua ăn trưa 45k, đổ xăng 70k"))
                .extracting(ParsedEntry::date).containsExactly(yesterday, yesterday);
        assertThat(entries("ăn trưa 45k, đổ xăng 70k, hôm qua"))
                .extracting(ParsedEntry::date).containsExactly(yesterday, yesterday);
        assertThat(entries("ăn trưa 45k, hôm qua đổ xăng 70k"))
                .extracting(ParsedEntry::date).containsExactly(TODAY, yesterday);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "null", value = {
            "cà phê 45              | AMBIGUOUS_AMOUNT | Cà phê   | 45000",
            "ăn trưa 45k, cà phê 30 | AMBIGUOUS_AMOUNT | Cà phê   | 30000",
            "mua giày 1 triệu 2     | AMBIGUOUS_AMOUNT | Mua giày | 1200000",
            "mua giày 1.200k        | AMBIGUOUS_AMOUNT | Mua giày | null",
            "mua giày 1.5tr2        | AMBIGUOUS_AMOUNT | Mua giày | null",
            "mua giày 2026          | AMBIGUOUS_AMOUNT | Mua giày | null",
            "ăn trưa 0k             | INVALID_AMOUNT   | Ăn trưa  | null",
            "mua nhà 11 tỷ          | INVALID_AMOUNT   | Mua nhà  | null",
            "mua nhà 99999999999999999999999 tỷ | INVALID_AMOUNT | Mua nhà | null",
            "31/2 ăn trưa 45k       | INVALID_DATE     | Ăn trưa  | null",
            "26/12/2026 ăn trưa 45k | INVALID_DATE     | Ăn trưa  | null",
            "24/12/2025 ăn trưa 45k | INVALID_DATE     | Ăn trưa  | null",
    })
    void asksBack(String message, Reason reason, String description, Long suggestedAmount) {
        NeedsClarification clarification = clarification(message);
        assertThat(clarification.reason()).isEqualTo(reason);
        assertThat(clarification.description()).isEqualTo(description);
        assertThat(clarification.suggestedAmount()).isEqualTo(suggestedAmount);
    }

    @Test
    void reportsWhereTheAmbiguousAmountIs() {
        NeedsClarification clarification = clarification("ăn trưa 45k, cà phê 30, hôm qua");
        assertThat(clarification.textBefore()).isEqualTo("ăn trưa 45k, cà phê ");
        assertThat(clarification.textAfter()).isEqualTo(", hôm qua");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "   ",
            "hôm nay trời đẹp ghê",
            "hôm qua",
            "45k",
            "5 người đi chơi",
            "gọi 0912345678",
            // Questions and commands
            "tháng này ăn uống hết bao nhiêu",
            "45k ăn trưa à?",
            "hủy",
            "sửa 50k",
            "sửa thành 50k",
            "không 50k",
            "đúng 50k",
            // Amounts these rules must not guess
            "sáng bún ba chục, chiều trà sữa hai lăm nghìn",
            "sáng bún ba chục, trà sữa 25k",
            "ăn tối 2 trăm 50k",
            "ăn trưa 40-50k",
            "ăn trưa 45k x 2",
            "ăn trưa 100k/2",
            "bún 45k mỗi tô",
            "mua giày 2 củ",
            "mua 1/2 kg thịt 100k",
            // Dates these rules must not guess
            "thứ 2 ăn phở 45k",
            "ngày 20 ăn phở 45k",
            "chủ nhật ăn phở 45k",
            "tuần trước ăn phở 45k",
            "hôm qua ăn phở 45k hôm nay ăn bún 30k",
    })
    void doesNotGuess(String message) {
        assertThat(parse(message)).isInstanceOf(NotUnderstood.class);
    }

    @Test
    void readsDecomposedUnicode() {
        String message = Normalizer.normalize("hôm qua ăn trưa 45 nghìn", Normalizer.Form.NFD);
        ParsedEntry entry = single(message);
        assertThat(entry.amount()).isEqualTo(45000);
        assertThat(entry.date()).isEqualTo(TODAY.minusDays(1));
        assertThat(entry.category().getName()).isEqualTo("Ăn uống");
    }

    @Test
    void shortensLongDescription() {
        assertThat(single("ăn " + "x".repeat(500) + " 45k").description()).hasSize(200);
    }

    private ParseResult parse(String message) {
        return parser.parse(message, TODAY, categories);
    }

    private NeedsClarification clarification(String message) {
        return assertThat(parse(message)).asInstanceOf(type(NeedsClarification.class)).actual();
    }

    private List<ParsedEntry> entries(String message) {
        return assertThat(parse(message)).asInstanceOf(type(Understood.class)).actual().entries();
    }

    private ParsedEntry single(String message) {
        List<ParsedEntry> entries = entries(message);
        assertThat(entries).hasSize(1);
        return entries.getFirst();
    }
}
