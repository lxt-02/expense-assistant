package com.expenseassistant.statistics;

import static com.expenseassistant.SignedIn.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expenseassistant.BotChat;
import com.expenseassistant.SignedIn;
import com.expenseassistant.TestcontainersConfiguration;
import com.expenseassistant.category.Category;
import com.expenseassistant.category.CategoryRepository;
import com.expenseassistant.common.Money;
import com.expenseassistant.ledger.CreateEntryRequest;
import com.expenseassistant.ledger.LedgerService;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** The charts, the export and the answers of the bot, all on the same entries. */
@Import({TestcontainersConfiguration.class, SignedIn.class, BotChat.class})
@SpringBootTest
@AutoConfigureMockMvc
class StatisticsTests {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private SignedIn signedIn;
    @Autowired
    private BotChat bot;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private LedgerService ledgerService;
    @Autowired
    private Clock clock;

    private Long userId;
    private String zaloUserId;
    private LocalDate today;
    private LocalDate lastMonth;

    @BeforeEach
    void setUp() {
        userId = signedIn.newUser();
        zaloUserId = bot.link(userId);
        today = LocalDate.now(clock);
        lastMonth = YearMonth.from(today).minusMonths(1).atDay(3);
        add("Ăn uống", 300_000, "Ăn trưa", today);
        add("Đi lại", 100_000, "Đổ xăng", today);
        add("Lương", 9_000_000, "Lương", today);
        add("Ăn uống", 250_000, "=1+1 \"x\"", lastMonth);
        Long cancelled = add("Mua sắm", 999_000, "Giày", today);
        ledgerService.cancel(userId, cancelled);
    }

    @Test
    void chartsLeaveOutCancelledEntries() throws Exception {
        String month = YearMonth.from(today).toString();
        read("/api/stats/summary?from=" + month + "-01").andExpect(jsonPath("$.expense").value(400_000))
                .andExpect(jsonPath("$.income").value(9_000_000)).andExpect(jsonPath("$.count").value(3));
        read("/api/stats/daily?month=" + month).andExpect(jsonPath("$", hasSize(today.lengthOfMonth())))
                .andExpect(jsonPath("$[%d].expense".formatted(today.getDayOfMonth() - 1)).value(400_000))
                .andExpect(jsonPath("$[0].date").value(month + "-01"));
        read("/api/stats/categories?month=" + month).andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].categoryName").value("Ăn uống"))
                .andExpect(jsonPath("$[0].percent").value(75.0));
        read("/api/stats/monthly").andExpect(jsonPath("$", hasSize(6)))
                .andExpect(jsonPath("$[5].month").value(month))
                .andExpect(jsonPath("$[4].expense").value(250_000));
    }

    @Test
    void rejectsBadParameters() throws Exception {
        read("/api/stats/monthly?months=99").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"));
        read("/api/stats/daily?month=2026-13").andExpect(status().isBadRequest());
        read("/api/stats/daily").andExpect(status().isBadRequest());
    }

    @Test
    void exportsForExcel() throws Exception {
        byte[] bytes = read("/api/entries/export?to=" + lastMonth).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(new String(bytes, StandardCharsets.UTF_8)).isEqualTo("""
                \uFEFFNgày,Loại,Danh mục,Mô tả,Số tiền\r
                %s,Chi,"Ăn uống","'=1+1 ""x""\",250000\r
                """.formatted(lastMonth));
    }

    @Test
    void botAnswersWithTheSameTotals() {
        assertThat(ask("Tháng này tiêu bao nhiêu?")).isEqualTo("Tháng này bạn đã chi 400.000 đ, gồm 2 khoản.");
        assertThat(ask("tháng này ăn uống hết bao nhiêu"))
                .isEqualTo("Tháng này bạn đã chi 300.000 đ (Ăn uống), gồm 1 khoản.");
        assertThat(ask("thang nay ton nhat khoan gi"))
                .isEqualTo("Tháng này tốn nhất là Ăn uống: 300.000 đ, chiếm 75% tổng chi.");
        assertThat(ask("tháng này tiêu nhiều hơn tháng trước không?")).isEqualTo(
                "Tháng này bạn đã chi 400.000 đ, nhiều hơn tháng trước 150.000 đ (tháng trước: 250.000 đ).");
        assertThat(ask("tháng này thu nhập bao nhiêu")).startsWith("Tháng này bạn đã thu 9.000.000 đ");
        assertThat(ask("hôm qua mua sắm hết bao nhiêu"))
                .isEqualTo("Chưa có khoản nào (Mua sắm) trong hôm qua.");
        assertThat(ask("còn bao nhiêu tiền ăn?")).startsWith("Bạn chưa đặt ngân sách cho Ăn uống");
        assertThat(ask("lãi suất ngân hàng bao nhiêu?")).startsWith("Mình trả lời được những câu như:");
    }

    @Test
    void botAnswersAboutTheBudget() throws Exception {
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/budgets")
                .with(as(userId)).contentType("application/json").content("{\"amount\": 1000000}"));
        assertThat(ask("ngân sách tháng này còn bao nhiêu")).isEqualTo("Tổng chi còn %s trong ngân sách tháng này (đã chi %s trên %s)."
                .formatted(Money.format(600_000), Money.format(400_000), Money.format(1_000_000)));
    }

    private String ask(String question) {
        return bot.say(zaloUserId, question);
    }

    private ResultActions read(String url) throws Exception {
        return mockMvc.perform(get(url).with(as(userId)));
    }

    private Long add(String category, long amount, String description, LocalDate date) {
        Long categoryId = categoryRepository.findByUserIdOrderById(userId).stream()
                .filter(candidate -> candidate.getName().equals(category)).findFirst().map(Category::getId).orElseThrow();
        return ledgerService.create(userId, new CreateEntryRequest(categoryId, amount, description, date)).getId();
    }
}
