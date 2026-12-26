package com.expenseassistant.report;

import static com.expenseassistant.SignedIn.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.expenseassistant.BotChat;
import com.expenseassistant.SignedIn;
import com.expenseassistant.TestcontainersConfiguration;
import com.expenseassistant.zalo.MessageRefusedException;
import com.expenseassistant.zalo.OutboundMessageWorker;
import com.expenseassistant.zalo.ZaloSender;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Weekly reports and the monthly limit of messages. */
@Import({TestcontainersConfiguration.class, SignedIn.class, BotChat.class})
@SpringBootTest
@AutoConfigureMockMvc
class WeeklyReportTests {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private SignedIn signedIn;
    @Autowired
    private BotChat bot;
    @Autowired
    private WeeklyReports weeklyReports;
    @Autowired
    private OutboundMessageWorker messageWorker;
    @Autowired
    private JdbcClient jdbcClient;
    @MockitoBean
    private ZaloSender zaloSender;

    private Long userId;
    private String zaloUserId;

    @BeforeEach
    void setUp() throws Exception {
        jdbcClient.sql("TRUNCATE outbound_messages, monthly_quota").update();
        jdbcClient.sql("UPDATE users SET weekly_report = FALSE").update();
        userId = signedIn.newUser();
        zaloUserId = bot.link(userId);
        mockMvc.perform(patch("/api/me/settings").with(as(userId)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"weeklyReport\": true}"))
                .andExpect(jsonPath("$.weeklyReport").value(true))
                .andExpect(jsonPath("$.aiConsent").value(false));
    }

    @Test
    void writesOneReportEvenIfTwoApplicationsRun() {
        bot.say(zaloUserId, "ăn trưa 45k, đổ xăng 70k, nhận lương 9tr");
        CompletableFuture.allOf(CompletableFuture.runAsync(weeklyReports::writeReports),
                CompletableFuture.runAsync(weeklyReports::writeReports)).join();
        weeklyReports.writeReports();
        assertThat(reports()).containsExactly("""
                Tổng kết tuần này: đã chi 115.000 đ, thu 9.000.000 đ.
                Nhiều nhất: Đi lại 70.000 đ, Ăn uống 45.000 đ.
                Nhiều hơn tuần trước 115.000 đ.""");
    }

    @Test
    void writesNothingWithoutEntriesOrPermission() throws Exception {
        weeklyReports.writeReports();
        bot.say(zaloUserId, "ăn trưa 45k");
        mockMvc.perform(patch("/api/me/settings").with(as(userId)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"weeklyReport\": false}"));
        weeklyReports.writeReports();
        assertThat(reports()).isEmpty();
    }

    @Test
    void keepsTheLastMessagesOfTheMonthForReplies() {
        bot.say(zaloUserId, "ăn trưa 45k");
        weeklyReports.writeReports();
        setSent(2_700);
        sendAll();
        assertThat(statuses()).containsExactly("SENT", "SKIPPED");
        assertThat(sent()).isEqualTo(2_701);
    }

    @Test
    void recordsButDoesNotReplyWhenTheMonthIsUsedUp() {
        setSent(3_000);
        assertThat(bot.say(zaloUserId, "ăn trưa 45k")).startsWith("Đã ghi");
        sendAll();
        assertThat(statuses()).containsExactly("SKIPPED");
        verify(zaloSender, never()).send(any(), any());
    }

    @Test
    void doesNotRetryWhenTheUserBlockedTheBot() {
        doThrow(new MessageRefusedException("blocked")).when(zaloSender).send(any(), any());
        bot.say(zaloUserId, "ăn trưa 45k");
        sendAll();
        assertThat(statuses()).containsExactly("FAILED");
        assertThat(sent()).isZero();
    }

    private void sendAll() {
        while (messageWorker.sendNext()) {
            // Continue until no message is ready
        }
    }

    private void setSent(int sent) {
        jdbcClient.sql("INSERT INTO monthly_quota VALUES (:month, :sent)")
                .param("month", LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).withDayOfMonth(1))
                .param("sent", sent).update();
    }

    private int sent() {
        return jdbcClient.sql("SELECT coalesce(sum(sent), 0) FROM monthly_quota").query(Integer.class).single();
    }

    private List<String> statuses() {
        return jdbcClient.sql("SELECT status FROM outbound_messages ORDER BY id").query(String.class).list();
    }

    private List<String> reports() {
        return jdbcClient.sql("SELECT text FROM outbound_messages WHERE report_user_id = :id")
                .param("id", userId).query(String.class).list();
    }
}
