package com.expenseassistant.link;

import static com.expenseassistant.SignedIn.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expenseassistant.BotChat;
import com.expenseassistant.SignedIn;
import com.expenseassistant.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@Import({TestcontainersConfiguration.class, SignedIn.class, BotChat.class})
@SpringBootTest
@AutoConfigureMockMvc
class ZaloLinkTests {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private SignedIn signedIn;
    @Autowired
    private BotChat bot;
    @Autowired
    private JdbcClient jdbcClient;

    private Long userId;
    private String zaloUserId;

    @BeforeEach
    void setUp() {
        jdbcClient.sql("DELETE FROM zalo_links").update();
        userId = signedIn.newUser();
        zaloUserId = BotChat.newZaloUser();
    }

    @Test
    void linksWithTheCodeOnlyOnce() throws Exception {
        String code = newCode();
        assertThat(code).matches("[A-Z2-9]{6}");
        assertThat(bot.say(zaloUserId, " " + code.toLowerCase() + " "))
                .isEqualTo("Đã liên kết. Bạn nhắn thử: ăn trưa 45k");
        assertThat(bot.say(BotChat.newZaloUser(), code)).startsWith("Mã không đúng hoặc đã hết hạn");
        assertThat(bot.say(zaloUserId, "ăn trưa 45k")).startsWith("Đã ghi");

        mockMvc.perform(get("/api/zalo-link").with(as(userId)))
                .andExpect(jsonPath("$.linked").value(true))
                .andExpect(jsonPath("$.linkedAt").isNotEmpty());
        mockMvc.perform(get("/api/me").with(as(userId)))
                .andExpect(jsonPath("$.zaloLinked").value(true))
                .andExpect(jsonPath("$.aiConsent").value(true));
        requestCode().andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ALREADY_LINKED"));
    }

    @Test
    void newCodeReplacesTheOldOneAndCodesExpire() throws Exception {
        String first = newCode();
        String second = newCode();
        assertThat(bot.say(zaloUserId, first)).startsWith("Mã không đúng");
        jdbcClient.sql("UPDATE link_codes SET expires_at = now()").update();
        assertThat(bot.say(zaloUserId, second)).startsWith("Mã không đúng");
    }

    @Test
    void waitsAfterFiveWrongCodes() throws Exception {
        String code = newCode();
        for (int i = 0; i < 5; i++) {
            assertThat(bot.say(zaloUserId, "WRONG" + (i + 2))).startsWith("Mã không đúng");
        }
        assertThat(bot.say(zaloUserId, code)).contains("chờ 15 phút");
        jdbcClient.sql("UPDATE link_attempts SET blocked_until = now()").update();
        assertThat(bot.say(zaloUserId, "WRONG9")).startsWith("Mã không đúng");
        assertThat(bot.say(zaloUserId, code)).startsWith("Đã liên kết");
    }

    @Test
    void refusesZaloAccountOfAnotherUser() throws Exception {
        String otherZalo = bot.link(signedIn.newUser());
        String code = newCode();
        assertThat(bot.say(otherZalo, code)).contains("hủy liên kết cũ trước");
        assertThat(bot.say(zaloUserId, code)).startsWith("Đã liên kết");
    }

    @Test
    void allowsTwentyLinkedUsers() throws Exception {
        String code = newCode();
        for (int i = 0; i < ZaloLinkService.MAX_LINKS; i++) {
            bot.link(signedIn.newUser());
        }
        assertThat(bot.say(zaloUserId, code)).contains("đủ người");
        requestCode().andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TRIAL_FULL"));
    }

    @Test
    void unlinkStopsRecordingAndKeepsTheLedger() throws Exception {
        String zalo = bot.link(userId);
        bot.say(zalo, "ăn trưa 45k");
        bot.say(zalo, "cà phê 45");
        mockMvc.perform(delete("/api/zalo-link").with(as(userId))).andExpect(status().isNoContent());

        assertThat(jdbcClient.sql("SELECT DISTINCT status FROM outbound_messages WHERE chat_id = :id")
                .param("id", zalo).query(String.class).list()).containsExactly("SKIPPED");
        assertThat(bot.say(zalo, "đổ xăng 70k")).contains("chưa liên kết");
        mockMvc.perform(get("/api/entries").with(as(userId)))
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].source").value("ZALO"));
    }

    private String newCode() throws Exception {
        return JsonPath.read(requestCode().andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString(), "$.code");
    }

    private ResultActions requestCode() throws Exception {
        return mockMvc.perform(post("/api/zalo-link/code").with(as(userId))
                .contentType(MediaType.APPLICATION_JSON).content("{\"aiConsent\": true}"));
    }
}
