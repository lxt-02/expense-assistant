package com.expenseassistant.zalo.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expenseassistant.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "app.zalo.mode=webhook", "app.zalo.bot-token=SECRET:1", "app.zalo.webhook-secret=webhook-secret",
        "app.zalo.webhook-url=https://example.com/webhooks/zalo"})
@AutoConfigureMockMvc
class ZaloWebhookTests {

    private static final FakeZalo ZALO = new FakeZalo();

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcClient jdbcClient;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("app.zalo.api-url", ZALO::url);
    }

    @AfterAll
    static void stop() {
        ZALO.close();
    }

    @Test
    void storesMessageOnceAndRegistersItself() throws Exception {
        for (int i = 0; i < 5; i++) {
            call("webhook-secret", ZaloApiTests.UPDATE).andExpect(status().isOk());
        }
        assertThat(jdbcClient.sql("SELECT content FROM inbound_events WHERE event_key = 'u1:m1'")
                .query(String.class).list()).containsExactly("ăn trưa 45k");
        assertThat(ZALO.calls).anyMatch(call -> call.startsWith("/botSECRET:1/setWebhook")
                && call.contains("https://example.com/webhooks/zalo"));
    }

    @Test
    void rejectsWrongSecret() throws Exception {
        call("webhook-secreT", ZaloApiTests.UPDATE.replace("m1", "m2")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/webhooks/zalo").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        assertThat(jdbcClient.sql("SELECT count(*) FROM inbound_events WHERE event_key = 'u1:m2'")
                .query(Integer.class).single()).isZero();
    }

    @Test
    void acceptsUnreadableBodyWithoutStoringIt() throws Exception {
        call("webhook-secret", "{oops").andExpect(status().isOk());
    }

    private ResultActions call(String secret, String body) throws Exception {
        return mockMvc.perform(post("/webhooks/zalo").header("X-Bot-Api-Secret-Token", secret)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
