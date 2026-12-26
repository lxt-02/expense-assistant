package com.expenseassistant.account;

import static com.expenseassistant.SignedIn.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expenseassistant.BotChat;
import com.expenseassistant.SignedIn;
import com.expenseassistant.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@Import({TestcontainersConfiguration.class, SignedIn.class, BotChat.class})
@SpringBootTest
@AutoConfigureMockMvc
class AccountDeletionTests {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private SignedIn signedIn;
    @Autowired
    private BotChat bot;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JdbcClient jdbcClient;

    @Test
    void erasesEverythingOfTheUserAndNothingElse() throws Exception {
        Long userId = userWithPassword();
        Long neighbour = signedIn.newUser();
        String zaloUserId = bot.link(userId);
        String neighbourZalo = bot.link(neighbour);
        bot.say(zaloUserId, "ăn trưa 45k");
        bot.say(zaloUserId, "cà phê 45");
        bot.say(neighbourZalo, "ăn trưa 45k");

        delete(userId, "wrong").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WRONG_PASSWORD"));
        delete(userId, "right password").andExpect(status().isNoContent());

        assertThat(count("users WHERE id = " + userId)).isZero();
        assertThat(count("inbound_events WHERE zalo_user_id = '" + zaloUserId + "'")).isZero();
        assertThat(count("outbound_messages WHERE chat_id = '" + zaloUserId + "'")).isZero();
        assertThat(count("ledger_entries WHERE user_id = " + neighbour)).isEqualTo(1);
        assertThat(bot.say(zaloUserId, "ăn trưa 45k")).contains("chưa liên kết");
    }

    private Long userWithPassword() {
        Long userId = signedIn.newUser();
        jdbcClient.sql("UPDATE users SET password_hash = :hash WHERE id = :id")
                .param("hash", passwordEncoder.encode("right password")).param("id", userId).update();
        return userId;
    }

    private ResultActions delete(Long userId, String password) throws Exception {
        return mockMvc.perform(post("/api/me/delete").with(as(userId)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\": \"" + password + "\"}"));
    }

    private int count(String condition) {
        return jdbcClient.sql("SELECT count(*) FROM " + condition).query(Integer.class).single();
    }
}
