package com.expenseassistant.conversation;

import static org.assertj.core.api.Assertions.assertThat;

import com.expenseassistant.TestcontainersConfiguration;
import com.expenseassistant.category.CategoryRepository;
import com.expenseassistant.category.DefaultCategories;
import com.expenseassistant.ledger.LedgerEntry;
import com.expenseassistant.ledger.LedgerEntryRepository;
import com.expenseassistant.ledger.LedgerService;
import com.expenseassistant.ledger.UpdateEntryRequest;
import com.expenseassistant.user.User;
import com.expenseassistant.user.UserRepository;
import com.expenseassistant.zalo.InboundEventQueue;
import com.expenseassistant.zalo.InboundEventWorker;
import com.expenseassistant.zalo.IncomingMessage;
import com.expenseassistant.zalo.ZaloLink;
import com.expenseassistant.zalo.ZaloLinkRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Talks to the bot like a Zalo user would. Every test uses its own user. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class ConversationTests {

    @Autowired
    private InboundEventQueue eventQueue;
    @Autowired
    private InboundEventWorker eventWorker;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private ZaloLinkRepository zaloLinkRepository;
    @Autowired
    private LedgerEntryRepository entryRepository;
    @Autowired
    private LedgerService ledgerService;
    @Autowired
    private PendingQuestionStore questionStore;
    @Autowired
    private JdbcClient jdbcClient;

    private Long userId;
    private String zaloUserId;
    private Instant now;

    @BeforeEach
    void setUp() {
        zaloUserId = "zalo-" + UUID.randomUUID();
        userId = userRepository.save(new User(zaloUserId + "@example.com", "hash")).getId();
        categoryRepository.saveAll(DefaultCategories.forUser(userId));
        zaloLinkRepository.save(new ZaloLink(zaloUserId, userId));
        now = Instant.now();
    }

    @ParameterizedTest
    @ValueSource(strings = {"đúng", "45k", "45"})
    void recordsAfterTheAmountIsConfirmed(String answer) {
        assertThat(say("cà phê 45")).isEqualTo("Cà phê là 45.000 đ phải không? Trả lời: đúng, hoặc nhắn số khác.");
        assertThat(entries()).isEmpty();
        assertThat(say(answer)).startsWith("Đã ghi: Cà phê 45.000 đ");
        assertThat(entries()).containsExactly("Cà phê 45000 ACTIVE");
    }

    @ParameterizedTest
    @ValueSource(strings = {"50k", "không, 50k", "sửa 50k"})
    void recordsAnotherAmountInsteadOfTheSuggestion(String answer) {
        say("ăn trưa 30k");
        say("cà phê 45");
        say(answer);
        assertThat(entries()).containsExactly("Ăn trưa 30000 ACTIVE", "Cà phê 50000 ACTIVE");
    }

    @Test
    void recordsTheWholeMessageAfterAllAnswers() {
        assertThat(say("ăn trưa 45, đổ xăng 70k, trà sữa 30")).startsWith("Ăn trưa là 45.000 đ");
        assertThat(say("đúng")).startsWith("Trà sữa là 30.000 đ");
        assertThat(say("35k")).startsWith("Đã ghi 3 khoản");
        assertThat(entries()).containsExactly(
                "Ăn trưa 45000 ACTIVE", "Đổ xăng 70000 ACTIVE", "Trà sữa 35000 ACTIVE");
    }

    @Test
    void asksForTheAmountWhenThereIsNoSuggestion() {
        assertThat(say("mua giày 1.200k")).startsWith("Mua giày là bao nhiêu tiền?");
        assertThat(say("đúng")).startsWith("Bạn nhắn số tiền");
        assertThat(say("1tr2")).startsWith("Đã ghi: Mua giày 1.200.000 đ");
    }

    @ParameterizedTest
    @ValueSource(strings = {"không", "hủy"})
    void recordsNothingAfterNo(String answer) {
        say("ăn trưa 30k");
        say("cà phê 45");
        assertThat(say(answer)).startsWith("Mình không ghi gì");
        assertThat(entries()).containsExactly("Ăn trưa 30000 ACTIVE");
        assertThat(say("đúng")).startsWith("Hiện mình không chờ");
    }

    @Test
    void newMessageDropsTheQuestion() {
        say("cà phê 45");
        assertThat(say("đổ xăng 70k")).startsWith("Đã ghi: Đổ xăng");
        assertThat(say("đúng")).startsWith("Hiện mình không chờ");
        assertThat(entries()).containsExactly("Đổ xăng 70000 ACTIVE");
    }

    @Test
    void questionExpiresAfterTenMinutes() {
        say("cà phê 45");
        now = now.plus(Duration.ofMinutes(10));
        assertThat(say("đúng")).startsWith("Hiện mình không chờ");
        assertThat(entries()).isEmpty();
    }

    @Test
    void deletesOnlyExpiredQuestions() {
        questionStore.save(userId, PendingQuestion.amount(LocalDate.now(), "a", "b", 1L), now);
        questionStore.deleteExpired();
        assertThat(questionStore.take(userId, now)).isPresent();

        questionStore.save(userId, PendingQuestion.amount(LocalDate.now(), "a", "b", 1L),
                now.minus(Duration.ofMinutes(21)));
        questionStore.deleteExpired();
        assertThat(jdbcClient.sql("SELECT count(*) FROM pending_questions WHERE user_id = :id")
                .param("id", userId).query(Integer.class).single()).isZero();
    }

    @Test
    void keepsTheDateOfTheOriginalMessage() {
        // 16:59 UTC is 23:59 in Vietnam, the answer comes after midnight
        now = Instant.parse("2026-12-24T16:59:00Z");
        say("cà phê 45");
        now = now.plus(Duration.ofMinutes(5));
        assertThat(say("đúng")).contains("24/12");
    }

    @Test
    void confirmsLargeEntries() {
        assertThat(say("mua xe 9999999đ")).startsWith("Đã ghi");
        assertThat(say("mua xe 10tr, ăn trưa 45k"))
                .isEqualTo("Bạn muốn ghi Mua xe 10.000.000 đ? Trả lời: đúng hoặc không.");
        assertThat(entries()).hasSize(1);
        assertThat(say("đúng")).startsWith("Đã ghi 2 khoản");
        assertThat(entries()).hasSize(3);

        say("mua nhà 2 tỷ");
        assertThat(say("không")).startsWith("Mình không ghi gì");
        assertThat(entries()).hasSize(3);
    }

    @Test
    void confirmsLargeAmountAfterAmbiguousOne() {
        say("mua xe 20 triệu 5");
        assertThat(say("đúng")).startsWith("Bạn muốn ghi Mua xe 20.500.000 đ?");
        assertThat(say("đúng")).startsWith("Đã ghi: Mua xe 20.500.000 đ");
    }

    @Test
    void cancelsAllEntriesOfTheLastMessageOnly() {
        say("cà phê 30k");
        say("ăn trưa 45k, đổ xăng 70k");
        assertThat(say("hủy")).startsWith("Đã hủy 2 khoản:");
        assertThat(entries()).containsExactly(
                "Cà phê 30000 ACTIVE", "Ăn trưa 45000 CANCELLED", "Đổ xăng 70000 CANCELLED");
        assertThat(say("hủy")).startsWith("Lần ghi gần nhất đã được hủy rồi");
        assertThat(entries().getFirst()).isEqualTo("Cà phê 30000 ACTIVE");
    }

    @Test
    void cancelsWhenBothMessagesArriveTogether() {
        receive("ăn trưa 45k");
        receive("hủy");
        processAll();
        assertThat(entries()).containsExactly("Ăn trưa 45000 CANCELLED");
    }

    @Test
    void editsTheLastEntry() {
        say("ăn trưa 45k");
        assertThat(say("sửa 50k")).isEqualTo("Đã sửa Ăn trưa thành 50.000 đ.");
        assertThat(say("sửa 55k")).isEqualTo("Đã sửa Ăn trưa thành 55.000 đ.");
        assertThat(say("sửa 50")).startsWith("Bạn nhắn kèm số tiền mới");
        assertThat(say("sửa 0k")).startsWith("Số tiền phải từ");
        assertThat(entries()).containsExactly("Ăn trưa 55000 ACTIVE");
    }

    @Test
    void asksWhichEntryToEdit() {
        say("ăn trưa 45k, đổ xăng 70k");
        assertThat(say("sửa 80k")).startsWith("Bạn muốn sửa khoản số mấy thành 80.000 đ?\n1. Ăn trưa");
        assertThat(say("5")).startsWith("Bạn muốn sửa khoản số mấy");
        assertThat(say("số 2")).isEqualTo("Đã sửa Đổ xăng thành 80.000 đ.");
        assertThat(entries()).containsExactly("Ăn trưa 45000 ACTIVE", "Đổ xăng 80000 ACTIVE");
    }

    @Test
    void confirmsLargeEdit() {
        say("mua xe 5tr");
        assertThat(say("sửa 15tr")).startsWith("Bạn muốn sửa Mua xe thành 15.000.000 đ?");
        assertThat(entries()).containsExactly("Mua xe 5000000 ACTIVE");
        assertThat(say("đúng")).isEqualTo("Đã sửa Mua xe thành 15.000.000 đ.");
        say("sửa 20tr");
        assertThat(say("không")).startsWith("Mình giữ nguyên");
        assertThat(entries()).containsExactly("Mua xe 15000000 ACTIVE");
    }

    @Test
    void changesNothingAfterOneDay() {
        assertThat(say("hủy")).startsWith("Không có khoản nào");
        say("ăn trưa 45k");
        now = now.plus(Duration.ofHours(24)).plusSeconds(60);
        assertThat(say("hủy")).startsWith("Không có khoản nào");
        assertThat(say("sửa 50k")).startsWith("Không có khoản nào");
        assertThat(entries()).containsExactly("Ăn trưa 45000 ACTIVE");
    }

    @Test
    void doesNotOverwriteChangesFromTheWeb() {
        say("ăn trưa 45k");
        LedgerEntry entry = entryRepository.findAll().stream()
                .filter(candidate -> candidate.getUserId().equals(userId)).findFirst().orElseThrow();
        ledgerService.update(userId, entry.getId(), new UpdateEntryRequest(
                entry.getCategory().getId(), 60000L, "Ăn trưa", entry.getEntryDate(), entry.getVersion()));

        assertThat(say("sửa 50k")).startsWith("Bạn đã sửa trên web").contains("60.000 đ");
        assertThat(say("hủy")).startsWith("Bạn đã sửa trên web");
        assertThat(entries()).containsExactly("Ăn trưa 60000 ACTIVE");
    }

    private void receive(String text) {
        eventQueue.add(new IncomingMessage(UUID.randomUUID().toString(), zaloUserId, zaloUserId, text, now));
    }

    private void processAll() {
        while (eventWorker.processNext()) {
            // Continue until no event is ready
        }
    }

    /** Sends one message and returns the reply. */
    private String say(String text) {
        receive(text);
        processAll();
        return jdbcClient.sql("SELECT text FROM outbound_messages WHERE chat_id = :id ORDER BY id DESC LIMIT 1")
                .param("id", zaloUserId).query(String.class).single();
    }

    private List<String> entries() {
        return jdbcClient.sql("""
                        SELECT concat_ws(' ', description, amount, status) FROM ledger_entries
                        WHERE user_id = :id ORDER BY id""")
                .param("id", userId).query(String.class).list();
    }
}
