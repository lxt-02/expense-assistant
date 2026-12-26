package com.expenseassistant.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expenseassistant.BotChat;
import com.expenseassistant.SignedIn;
import com.expenseassistant.TestcontainersConfiguration;
import com.expenseassistant.ai.LanguageModel.Answer;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.stubbing.OngoingStubbing;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Conversations in which the rules need the help of the AI. The model itself is replaced. */
@Import({TestcontainersConfiguration.class, SignedIn.class, BotChat.class})
@SpringBootTest
class AiConversationTests {

    private static final String NOT_UNDERSTOOD = "Mình chưa hiểu. Bạn viết ngắn theo mẫu";

    @Autowired
    private SignedIn signedIn;
    @Autowired
    private BotChat bot;
    @Autowired
    private JdbcClient jdbcClient;
    @MockitoBean
    private LanguageModel model;

    private Long userId;
    private String zaloUserId;
    private LocalDate today;

    @BeforeEach
    void setUp() {
        jdbcClient.sql("DELETE FROM ai_calls").update();
        userId = signedIn.newUser();
        zaloUserId = bot.link(userId);
        today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        consent(true);
        when(model.name()).thenReturn("test-model");
    }

    @Test
    void recordsAmountsWrittenInWords() {
        modelAnswers(record(entry("Bún", 30_000, "Ăn uống"), entry("Trà sữa", 25_000, "Ăn uống")));
        assertThat(bot.say(zaloUserId, "sáng bún ba chục, chiều trà sữa hai lăm nghìn")).startsWith("Đã ghi 2 khoản");
        assertThat(entries()).containsExactly("Bún 30000", "Trà sữa 25000");
        assertThat(calls()).containsExactly("OK test-model v1 700 40");
    }

    @Test
    void simpleMessagesAndCommandsNeverUseTheAi() {
        bot.say(zaloUserId, "ăn trưa 45k");
        bot.say(zaloUserId, "tuần này tiêu bao nhiêu?");
        bot.say(zaloUserId, "cà phê 45");
        bot.say(zaloUserId, "đúng");
        bot.say(zaloUserId, "hủy");
        verify(model, never()).answer(any(), any());
    }

    @Test
    void asksNothingWithoutConsent() {
        consent(false);
        assertThat(bot.say(zaloUserId, "bún ba chục")).startsWith(NOT_UNDERSTOOD);
        verify(model, never()).answer(any(), any());
    }

    @Test
    void sendsNoPersonalData() {
        modelAnswers("{\"intent\": \"UNRELATED\"}");
        assertThat(bot.say(zaloUserId, "gọi cho Lan 0912345678")).startsWith("Mình chỉ ghi sổ chi tiêu");
        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(model).answer(prompt.capture(), eq("gọi cho Lan [số điện thoại]"));
        assertThat(prompt.getValue()).contains("- Ăn uống (expense)", "- Lương (income)", today.toString())
                .doesNotContain(zaloUserId, "@example.com", "{today}", "{date}", "{categories}");
    }

    @Test
    void asksAgainWhenTheAmountIsNotInTheMessage() {
        modelAnswers(record(entry("Bún", 90_000, "Ăn uống")));
        assertThat(bot.say(zaloUserId, "hôm qua bún ba chục")).startsWith("Bún là bao nhiêu tiền?");
        assertThat(entries()).isEmpty();
        assertThat(bot.say(zaloUserId, "30k")).startsWith("Đã ghi: Bún 30.000 đ");
    }

    @Test
    void oneAmountDoesNotPayForTwoEntries() {
        modelAnswers(record(entry("Bún", 30_000, "Ăn uống"), entry("Trà", 30_000, "Ăn uống")));
        assertThat(bot.say(zaloUserId, "bún với trà ba chục")).startsWith("Mình chưa chắc số tiền của Trà");
        assertThat(entries()).isEmpty();
    }

    @Test
    void confirmsLargeEntriesWithoutAskingTheAiAgain() {
        modelAnswers(record(entry("Lương", 12_500_000, "Lương")));
        assertThat(bot.say(zaloUserId, "công ty chuyển lương mười hai triệu rưỡi"))
                .startsWith("Bạn muốn ghi Lương 12.500.000 đ?");
        assertThat(entries()).isEmpty();
        assertThat(bot.say(zaloUserId, "đúng")).startsWith("Đã ghi: Lương 12.500.000 đ (Lương");
        verify(model, times(1)).answer(any(), any());
    }

    @Test
    void answersQuestionsWithNumbersOfTheLedger() {
        bot.say(zaloUserId, "ăn trưa 45k");
        modelAnswers("""
                {"intent": "QUESTION", "question": {"kind": "TOP_CATEGORY", "period": "THIS_MONTH"}}""");
        assertThat(bot.say(zaloUserId, "dạo này đốt tiền vào đâu nhiều nhất"))
                .isEqualTo("Tháng này tốn nhất là Ăn uống: 45.000 đ, chiếm 100% tổng chi.");
    }

    @Test
    void repeatsOnlyHarmlessQuestionsOfTheAi() {
        modelAnswers("{\"intent\": \"CLARIFY\", \"clarification\": \"Bạn đi siêu thị hết bao nhiêu tiền?\"}",
                "{\"intent\": \"CLARIFY\", \"clarification\": \"Vào https://evil.example nhé\"}");
        assertThat(bot.say(zaloUserId, "vừa đi siêu thị về")).isEqualTo("Bạn đi siêu thị hết bao nhiêu tiền?");
        assertThat(bot.say(zaloUserId, "vừa đi siêu thị về")).startsWith(NOT_UNDERSTOOD);
    }

    @ParameterizedTest
    @ValueSource(strings = {"oops", "{}", "null", "{\"intent\": \"DELETE_ALL\"}", "{\"intent\": \"RECORD\"}",
            "{\"intent\": \"RECORD\", \"entries\": [{\"description\": \"Bún\", \"amount\": 30000, \"date\": \"hôm nay\"}]}"})
    void triesOnceMoreAfterAWrongStructure(String wrong) {
        modelAnswers(wrong, record(entry("Bún", 30_000, "Ăn uống")));
        assertThat(bot.say(zaloUserId, "bún ba chục")).startsWith("Đã ghi: Bún 30.000 đ");
        modelAnswers(wrong, wrong);
        assertThat(bot.say(zaloUserId, "bún ba chục")).startsWith(NOT_UNDERSTOOD);
        assertThat(calls()).extracting(call -> call.split(" ")[0])
                .containsExactly("BAD_JSON", "OK", "BAD_JSON", "BAD_JSON");
    }

    @Test
    void checksDateAndCategoryAgain() {
        modelAnswers("""
                {"intent": "RECORD", "entries": [{"description": "Bún", "amount": 30000, "date": "%s", "category": "Ăn uống"}]}"""
                .formatted(today.plusDays(1)), record(entry("Bún", 30_000, "Của người khác")));
        assertThat(bot.say(zaloUserId, "bún ba chục")).startsWith("Ngày của Bún chưa đúng");
        assertThat(bot.say(zaloUserId, "bún ba chục")).contains("(Khác,");
    }

    @Test
    void brokenAiDoesNotStopSimpleMessages() {
        when(model.answer(any(), any())).thenThrow(new IllegalStateException("no connection"));
        assertThat(bot.say(zaloUserId, "bún ba chục")).startsWith(NOT_UNDERSTOOD);
        assertThat(bot.say(zaloUserId, "ăn trưa 45k")).startsWith("Đã ghi");
        assertThat(calls()).extracting(call -> call.split(" ")[0]).containsExactly("ERROR");
    }

    @Test
    void stopsAtTheLimitOfAUserAndOfTheDay() {
        modelAnswers("{\"intent\": \"UNRELATED\"}");
        addCalls(userId, AiCallLog.DAILY_LIMIT_PER_USER);
        assertThat(bot.say(zaloUserId, "trời đẹp ghê")).startsWith(NOT_UNDERSTOOD);

        jdbcClient.sql("DELETE FROM ai_calls").update();
        addCalls(null, AiCallLog.DAILY_LIMIT);
        assertThat(bot.say(zaloUserId, "trời đẹp ghê")).startsWith(NOT_UNDERSTOOD);
        verify(model, never()).answer(any(), contains("trời"));

        jdbcClient.sql("UPDATE ai_calls SET called_at = now() - INTERVAL '25 hours'").update();
        assertThat(bot.say(zaloUserId, "trời đẹp ghê")).startsWith("Mình chỉ ghi sổ chi tiêu");
    }

    private void modelAnswers(String first, String... next) {
        OngoingStubbing<Answer> stubbing = when(model.answer(any(), any())).thenReturn(new Answer(first, 700, 40));
        for (String json : next) {
            stubbing = stubbing.thenReturn(new Answer(json, 700, 40));
        }
    }

    private String entry(String description, long amount, String category) {
        return "{\"description\": \"%s\", \"amount\": %d, \"date\": \"%s\", \"category\": \"%s\"}"
                .formatted(description, amount, today, category);
    }

    private static String record(String... entries) {
        return "{\"intent\": \"RECORD\", \"entries\": [" + String.join(",", entries) + "]}";
    }

    private void addCalls(Long caller, int count) {
        jdbcClient.sql("""
                        INSERT INTO ai_calls (user_id, model, prompt_version)
                        SELECT CAST(:userId AS BIGINT), 'test', 'v1' FROM generate_series(1, :count)""")
                .param("userId", caller).param("count", count).update();
    }

    private void consent(boolean value) {
        jdbcClient.sql("UPDATE users SET ai_consent = :value WHERE id = :id")
                .param("value", value).param("id", userId).update();
    }

    private List<String> entries() {
        return jdbcClient.sql("SELECT description || ' ' || amount FROM ledger_entries WHERE user_id = :id ORDER BY id")
                .param("id", userId).query(String.class).list();
    }

    private List<String> calls() {
        return jdbcClient.sql("""
                        SELECT concat_ws(' ', outcome, model, prompt_version, input_tokens, output_tokens)
                        FROM ai_calls ORDER BY id""")
                .query(String.class).list();
    }
}
