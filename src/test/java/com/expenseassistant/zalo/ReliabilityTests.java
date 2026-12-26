package com.expenseassistant.zalo;

import static org.assertj.core.api.Assertions.assertThat;

import com.expenseassistant.BotChat;
import com.expenseassistant.SignedIn;
import com.expenseassistant.TestcontainersConfiguration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

/** Stopped and parallel applications (NFR-03, NFR-04) and silent logs (NFR-08). */
@Import({TestcontainersConfiguration.class, SignedIn.class, BotChat.class})
@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
class ReliabilityTests {

    @Autowired
    private InboundEventQueue eventQueue;
    @Autowired
    private InboundEventWorker eventWorker;
    @Autowired
    private OutboundMessageWorker messageWorker;
    @Autowired
    private SignedIn signedIn;
    @Autowired
    private BotChat bot;
    @Autowired
    private TransactionTemplate transaction;
    @Autowired
    private JdbcClient jdbcClient;

    private final AtomicInteger messageNumber = new AtomicInteger();

    @BeforeEach
    void setUp() {
        jdbcClient.sql("TRUNCATE inbound_events, outbound_messages, ledger_entries, pending_questions").update();
    }

    @Test
    void losesAndRepeatsNothingWhenTheApplicationStops() {
        List<String> senders = senders(10);
        for (int i = 0; i < 10; i++) {
            senders.forEach(sender -> receive(sender, "ăn trưa 45k"));
        }
        for (int i = 0; i < 30; i++) {
            eventWorker.processNext();
        }
        // Stopped while five messages were in work: some only claimed, some with an unfinished transaction
        for (int i = 0; i < 5; i++) {
            InboundEvent claimed = eventQueue.claimNext().orElseThrow();
            if (i % 2 == 0) {
                transaction.executeWithoutResult(status -> {
                    eventQueue.markDone(claimed);
                    status.setRollbackOnly();
                });
            }
        }

        // The next start finds them after two minutes
        jdbcClient.sql("UPDATE inbound_events SET claimed_at = now() - INTERVAL '3 minutes'").update();
        processInParallel(2);
        assertThat(count("ledger_entries")).isEqualTo(100);
        assertThat(count("outbound_messages")).isEqualTo(100);
        assertThat(count("inbound_events WHERE status = 'DONE'")).isEqualTo(100);
    }

    @Test
    void twoApplicationsKeepTheOrderOfRecordAndCancel() {
        List<String> senders = senders(5);
        for (int i = 0; i < 10; i++) {
            for (String sender : senders) {
                receive(sender, "ăn trưa 45k");
                receive(sender, "hủy");
            }
        }
        processInParallel(4);
        assertThat(count("ledger_entries")).isEqualTo(50);
        assertThat(count("ledger_entries WHERE status = 'ACTIVE'")).isZero();
    }

    @Test
    void logsContainNoMessagesAmountsOrSenders(CapturedOutput output) {
        String sender = senders(1).getFirst();
        bot.say(sender, "mua kimcuong 1234567đ");
        bot.say(sender, "kimcuong rất đẹp 1234567 nhé bạn ơi");
        jdbcClient.sql("DELETE FROM pending_questions").update();
        // Makes the next message fail
        jdbcClient.sql("""
                UPDATE categories SET fallback = FALSE
                WHERE user_id = (SELECT user_id FROM zalo_links WHERE zalo_user_id = :id)""")
                .param("id", sender).update();
        receive(sender, "kimcuong 1234567đ");
        eventWorker.processNext();
        while (messageWorker.sendNext()) {
            // Continue until no message is ready
        }
        assertThat(output.getAll()).contains("done", "sent", "failed on attempt 1")
                .doesNotContain("kimcuong", "1234567", "1.234.567", sender);
    }

    private List<String> senders(int count) {
        List<String> senders = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            senders.add(bot.link(signedIn.newUser()));
        }
        return senders;
    }

    private void receive(String sender, String text) {
        eventQueue.add(new IncomingMessage(
                "m" + messageNumber.incrementAndGet(), sender, sender, text, Instant.now()));
    }

    private void processInParallel(int workers) {
        List<CompletableFuture<Void>> running = new ArrayList<>();
        for (int i = 0; i < workers; i++) {
            running.add(CompletableFuture.runAsync(() -> {
                while (count("inbound_events WHERE status NOT IN ('DONE', 'FAILED')") > 0) {
                    eventWorker.processNext();
                }
            }));
        }
        running.forEach(CompletableFuture::join);
    }

    private int count(String condition) {
        return jdbcClient.sql("SELECT count(*) FROM " + condition).query(Integer.class).single();
    }
}
