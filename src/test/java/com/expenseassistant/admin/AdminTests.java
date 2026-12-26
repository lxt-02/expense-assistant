package com.expenseassistant.admin;

import static com.expenseassistant.SignedIn.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expenseassistant.BotChat;
import com.expenseassistant.SignedIn;
import com.expenseassistant.TestcontainersConfiguration;
import com.expenseassistant.user.Role;
import com.expenseassistant.zalo.InboundEventQueue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

@Import({TestcontainersConfiguration.class, SignedIn.class, BotChat.class})
@SpringBootTest
@AutoConfigureMockMvc
class AdminTests {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private SignedIn signedIn;
    @Autowired
    private BotChat bot;
    @Autowired
    private InboundEventQueue eventQueue;
    @Autowired
    private JdbcClient jdbcClient;

    private String zaloUserId;

    @BeforeEach
    void setUp() {
        jdbcClient.sql("TRUNCATE inbound_events, outbound_messages, ledger_entries, pending_questions").update();
        zaloUserId = bot.link(signedIn.newUser());
        bot.say(zaloUserId, "ăn trưa 45k");
    }

    @Test
    void showsFailedEventWithoutContentAndRunsItAgain() throws Exception {
        long id = eventId();
        mockMvc.perform(post("/api/admin/failed-events/" + id + "/retry").with(as(1L, Role.ADMIN)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EVENT_NOT_FAILED"));
        failEvent();

        String page = mockMvc.perform(get("/api/admin/failed-events").with(as(1L, Role.ADMIN)))
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].errorType").value("SomeException"))
                .andReturn().getResponse().getContentAsString();
        assertThat(page).doesNotContain("trưa", "45", zaloUserId);
        mockMvc.perform(get("/api/admin/overview").with(as(1L, Role.ADMIN)))
                .andExpect(jsonPath("$.failedEvents").value(1)).andExpect(jsonPath("$.messageLimit").value(3000))
                .andExpect(jsonPath("$.month").isString()).andExpect(jsonPath("$.aiDailyLimit").value(400));
        mockMvc.perform(get("/actuator/metrics/app.events.failed").with(as(1L, Role.ADMIN)))
                .andExpect(jsonPath("$.measurements[0].value").value(1.0));

        mockMvc.perform(post("/api/admin/failed-events/" + id + "/retry").with(as(1L, Role.ADMIN)))
                .andExpect(status().isNoContent());
        assertThat(bot.say(zaloUserId, "đổ xăng 70k")).startsWith("Đã ghi: Đổ xăng");
        assertThat(jdbcClient.sql("SELECT count(*) FROM ledger_entries").query(Integer.class).single()).isEqualTo(2);
    }

    @Test
    void isClosedForUsers() throws Exception {
        for (String url : new String[] {"/api/admin/overview", "/api/admin/failed-events", "/actuator/metrics"}) {
            mockMvc.perform(get(url).with(as(1L))).andExpect(status().isForbidden());
            mockMvc.perform(get(url)).andExpect(status().isUnauthorized());
        }
        mockMvc.perform(get("/actuator/env").with(as(1L, Role.ADMIN))).andExpect(status().isForbidden());
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mockMvc.perform(post("/api/admin/failed-events/99999999/retry").with(as(1L, Role.ADMIN)))
                .andExpect(status().isNotFound());
    }

    @Test
    void replyKeepsTheTraceIdOfTheMessage() {
        assertThat(jdbcClient.sql("""
                        SELECT event.trace_id = message.trace_id FROM inbound_events event
                        JOIN outbound_messages message ON message.event_id = event.id""")
                .query(Boolean.class).single()).isTrue();
    }

    @Test
    void erasesTextAfterThirtyDaysAndKeepsTheEntry() {
        eventQueue.eraseOldContent();
        assertThat(contents()).isEqualTo(1);
        jdbcClient.sql("UPDATE inbound_events SET received_at = now() - INTERVAL '31 days'").update();
        eventQueue.eraseOldContent();
        assertThat(contents()).isZero();
        assertThat(jdbcClient.sql("SELECT count(*) FROM ledger_entries").query(Integer.class).single()).isEqualTo(1);
    }

    /** As if it had failed four times: nothing was saved. */
    private void failEvent() {
        jdbcClient.sql("DELETE FROM ledger_entries").update();
        jdbcClient.sql("DELETE FROM outbound_messages").update();
        jdbcClient.sql("UPDATE inbound_events SET status = 'FAILED', attempts = 4, error_type = 'SomeException'")
                .update();
    }

    private long eventId() {
        return jdbcClient.sql("SELECT id FROM inbound_events").query(Long.class).single();
    }

    private int contents() {
        return jdbcClient.sql("SELECT count(*) FROM inbound_events WHERE content IS NOT NULL")
                .query(Integer.class).single();
    }
}
