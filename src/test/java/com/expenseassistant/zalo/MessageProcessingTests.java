package com.expenseassistant.zalo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.expenseassistant.TestcontainersConfiguration;
import com.expenseassistant.category.CategoryRepository;
import com.expenseassistant.category.DefaultCategories;
import com.expenseassistant.user.User;
import com.expenseassistant.user.UserRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Not transactional: the queues depend on real commits. Every test uses its own Zalo user. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class MessageProcessingTests {

    /** 23:30 on 24/12 in Vietnam. */
    private static final Instant LATE_EVENING = Instant.parse("2026-12-24T16:30:00Z");

    @Autowired
    private InboundEventQueue eventQueue;
    @Autowired
    private InboundEventWorker eventWorker;
    @Autowired
    private OutboundMessageWorker messageWorker;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private ZaloLinkRepository zaloLinkRepository;
    @Autowired
    private JdbcClient jdbcClient;
    @MockitoBean
    private ZaloSender zaloSender;

    private String zaloUserId;

    @BeforeEach
    void setUp() {
        jdbcClient.sql("TRUNCATE inbound_events, outbound_messages, ledger_entries, pending_questions").update();
        zaloUserId = linkedZaloUser();
    }

    @Test
    void recordsEntriesAndReplies() {
        receive("ăn trưa 45k, đổ xăng 70k");
        processAll();

        assertThat(entries()).containsExactly(
                "1 Ăn trưa 45000 2026-12-24 ACTIVE", "2 Đổ xăng 70000 2026-12-24 ACTIVE");
        assertThat(replies()).containsExactly("""
                Đã ghi 2 khoản:
                1. Ăn trưa 45.000 đ (Ăn uống, 24/12)
                2. Đổ xăng 70.000 đ (Đi lại, 24/12)
                Nhắn “hủy” nếu sai.""");

        assertThat(messageWorker.sendNext()).isTrue();
        assertThat(messageWorker.sendNext()).isFalse();
        verify(zaloSender, times(1)).send(eq(zaloUserId), any());
    }

    @Test
    void recordsMessageOnceWhenDeliveredFiveTimesAtOnce() throws Exception {
        IncomingMessage message = message("ăn trưa 45k");
        List<Boolean> stored = runInParallel(5, () -> eventQueue.add(message).isPresent());
        processAll();

        assertThat(stored).containsOnlyOnce(true);
        assertThat(entries()).hasSize(1);
        assertThat(replies()).containsExactly("Đã ghi: Ăn trưa 45.000 đ (Ăn uống, 24/12). Nhắn “hủy” nếu sai.");
    }

    @Test
    void asksUnlinkedSenderToLink() {
        zaloUserId = "stranger-" + UUID.randomUUID();
        receive("ăn trưa 45k");
        processAll();

        assertThat(entries()).isEmpty();
        assertThat(replies()).singleElement().asString().contains("Liên kết Zalo");
    }

    @Test
    void recordsNothingWhenPartOfTheMessageIsUnclear() {
        receive("ăn trưa 45k, cà phê 45");
        receive("ăn trưa 45k, mua xe 10tr");
        receive("hôm nay trời đẹp ghê");
        processAll();

        assertThat(entries()).isEmpty();
        assertThat(replies()).hasSize(3);
        assertThat(replies().get(0)).startsWith("Cà phê là 45.000 đ phải không?");
        assertThat(replies().get(1)).contains("Mua xe 10.000.000 đ");
        assertThat(replies().get(2)).startsWith("Mình chưa hiểu");
    }

    @Test
    void keepsLaterMessagesWaitingWhileOneIsRetried() {
        String other = linkedZaloUser();
        // Without categories the handler fails, which stands for any temporary error
        deleteCategories();
        receive("ăn trưa 45k");
        receive("đổ xăng 70k");
        eventQueue.add(new IncomingMessage("1", other, other, "cà phê 30k", LATE_EVENING));
        processAll();

        assertThat(statuses()).containsExactly("RETRY", "RECEIVED");
        assertThat(replies()).isEmpty();
        assertThat(statuses(other)).containsExactly("DONE");

        Long userId = zaloLinkRepository.findByZaloUserId(zaloUserId).orElseThrow().getUserId();
        categoryRepository.saveAll(DefaultCategories.forUser(userId));
        makeRetriesDue();
        processAll();
        assertThat(statuses()).containsExactly("DONE", "DONE");
        assertThat(entries()).extracting(entry -> entry.split(" 2026")[0])
                .containsExactly("1 Ăn trưa 45000", "1 Đổ xăng 70000");
    }

    @Test
    void givesUpAfterThreeRetriesAndContinuesWithTheNextMessage() {
        deleteCategories();
        receive("ăn trưa 45k");
        receive("xin chào");
        for (int i = 0; i < 3; i++) {
            processAll();
            assertThat(statuses()).containsExactly("RETRY", "RECEIVED");
            makeRetriesDue();
        }
        processAll();

        assertThat(statuses()).containsExactly("FAILED", "DONE");
        assertThat(entries()).isEmpty();
    }

    @Test
    void takesOverEventOfStoppedWorkerWithoutRecordingTwice() {
        receive("ăn trưa 45k");
        InboundEvent claimedByStoppedWorker = eventQueue.claimNext().orElseThrow();
        assertThat(eventWorker.processNext()).isFalse();

        jdbcClient.sql("UPDATE inbound_events SET claimed_at = now() - INTERVAL '3 minutes'").update();
        processAll();
        // The first worker was only slow and still tries to finish
        eventWorker.process(claimedByStoppedWorker);

        assertThat(entries()).hasSize(1);
        assertThat(replies()).hasSize(1);
        assertThat(statuses()).containsExactly("DONE");
    }

    @Test
    void keepsOrderPerSenderWithSeveralWorkers() throws Exception {
        List<String> senders = List.of(zaloUserId, linkedZaloUser(), linkedZaloUser());
        for (int i = 1; i <= 20; i++) {
            for (String sender : senders) {
                eventQueue.add(new IncomingMessage("m" + i, sender, sender, "cà phê " + i + "k", LATE_EVENING));
            }
        }
        // A worker can find nothing ready while others are still busy, so each one keeps looking
        runInParallel(4, () -> {
            while (openEvents() > 0) {
                eventWorker.processNext();
            }
            return null;
        });

        for (String sender : senders) {
            List<Long> amounts = jdbcClient.sql("""
                            SELECT entry.amount FROM ledger_entries entry
                            JOIN inbound_events event ON event.id = entry.event_id
                            WHERE event.zalo_user_id = :sender ORDER BY entry.id""")
                    .param("sender", sender).query(Long.class).list();
            assertThat(amounts).hasSize(20).isSorted();
        }
    }

    @Test
    void retriesSendingThreeTimes() {
        receive("ăn trưa 45k");
        processAll();
        doThrow(new IllegalStateException("Zalo is down")).when(zaloSender).send(any(), any());
        for (int i = 0; i < 3; i++) {
            assertThat(messageWorker.sendNext()).isTrue();
            assertThat(messageWorker.sendNext()).isFalse();
            assertThat(messageStatus()).isEqualTo("PENDING");
            makeRetriesDue();
        }
        messageWorker.sendNext();
        assertThat(messageStatus()).isEqualTo("FAILED");
        assertThat(entries()).hasSize(1);
    }

    @Test
    void sendsAfterTemporaryError() {
        receive("ăn trưa 45k");
        processAll();
        doThrow(new IllegalStateException("Zalo is down")).doNothing().when(zaloSender).send(any(), any());
        messageWorker.sendNext();
        makeRetriesDue();
        messageWorker.sendNext();
        assertThat(messageStatus()).isEqualTo("SENT");
    }

    private String linkedZaloUser() {
        String id = "zalo-" + UUID.randomUUID();
        Long userId = userRepository.save(new User(id + "@example.com", "hash")).getId();
        categoryRepository.saveAll(DefaultCategories.forUser(userId));
        zaloLinkRepository.save(new ZaloLink(id, userId));
        return id;
    }

    private void deleteCategories() {
        jdbcClient.sql("""
                        DELETE FROM categories WHERE user_id =
                            (SELECT user_id FROM zalo_links WHERE zalo_user_id = :id)""")
                .param("id", zaloUserId).update();
    }

    private IncomingMessage message(String text) {
        return new IncomingMessage(UUID.randomUUID().toString(), zaloUserId, zaloUserId, text, LATE_EVENING);
    }

    private void receive(String text) {
        assertThat(eventQueue.add(message(text))).isPresent();
    }

    private void processAll() {
        while (eventWorker.processNext()) {
            // Continue until no event is ready
        }
    }

    private void makeRetriesDue() {
        jdbcClient.sql("UPDATE inbound_events SET next_attempt_at = now() WHERE status = 'RETRY'").update();
        jdbcClient.sql("UPDATE outbound_messages SET next_attempt_at = now() WHERE status = 'PENDING'").update();
    }

    private int openEvents() {
        return jdbcClient.sql("SELECT count(*) FROM inbound_events WHERE status NOT IN ('DONE', 'FAILED')")
                .query(Integer.class).single();
    }

    private List<String> entries() {
        return jdbcClient.sql("""
                        SELECT concat_ws(' ', line_no, description, amount, entry_date, status)
                        FROM ledger_entries WHERE event_id IN
                            (SELECT id FROM inbound_events WHERE zalo_user_id = :id) ORDER BY id""")
                .param("id", zaloUserId).query(String.class).list();
    }

    private List<String> replies() {
        return jdbcClient.sql("SELECT text FROM outbound_messages WHERE chat_id = :id ORDER BY id")
                .param("id", zaloUserId).query(String.class).list();
    }

    private String messageStatus() {
        return jdbcClient.sql("SELECT status FROM outbound_messages WHERE chat_id = :id")
                .param("id", zaloUserId).query(String.class).single();
    }

    private List<String> statuses() {
        return statuses(zaloUserId);
    }

    private List<String> statuses(String sender) {
        return jdbcClient.sql("SELECT status FROM inbound_events WHERE zalo_user_id = :id ORDER BY id")
                .param("id", sender).query(String.class).list();
    }

    private static <T> List<T> runInParallel(int threads, Callable<T> task) throws Exception {
        try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
            List<Future<T>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(task));
            }
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get());
            }
            return results;
        }
    }
}
