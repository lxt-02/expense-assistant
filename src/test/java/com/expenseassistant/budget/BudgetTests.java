package com.expenseassistant.budget;

import static com.expenseassistant.SignedIn.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expenseassistant.BotChat;
import com.expenseassistant.SignedIn;
import com.expenseassistant.TestcontainersConfiguration;
import com.expenseassistant.category.Category;
import com.expenseassistant.category.CategoryRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@Import({TestcontainersConfiguration.class, SignedIn.class, BotChat.class})
@SpringBootTest
@AutoConfigureMockMvc
class BudgetTests {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private SignedIn signedIn;
    @Autowired
    private BotChat bot;
    @Autowired
    private CategoryRepository categoryRepository;

    private Long userId;
    private String zaloUserId;

    @BeforeEach
    void setUp() {
        userId = signedIn.newUser();
        zaloUserId = bot.link(userId);
    }

    @Test
    void savesReplacesAndDeletes() throws Exception {
        bot.say(zaloUserId, "ăn trưa 45k, đổ xăng 70k");
        save("null", 200_000).andExpect(status().isOk()).andExpect(jsonPath("$.spent").value(115_000))
                .andExpect(jsonPath("$.categoryName").value((Object) null));
        String saved = save(category("Ăn uống").toString(), 100_000).andReturn().getResponse().getContentAsString();
        save(category("Ăn uống").toString(), 90_000).andExpect(jsonPath("$.remaining").value(45_000))
                .andExpect(jsonPath("$.percent").value(50));
        list().andExpect(jsonPath("$", hasSize(2))).andExpect(jsonPath("$[1].amount").value(90_000));

        String url = "/api/budgets/" + JsonPath.read(saved, "$.id");
        mockMvc.perform(delete(url).with(as(signedIn.newUser()))).andExpect(status().isNotFound());
        mockMvc.perform(delete(url).with(as(userId))).andExpect(status().isNoContent());
        list().andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void refusesIncomeCategoriesAndBadAmounts() throws Exception {
        save(category("Lương").toString(), 100_000).andExpect(status().isBadRequest());
        save("null", 0).andExpect(status().isBadRequest());
    }

    @Test
    void warnsOncePerLevelAndMonth() throws Exception {
        save(category("Ăn uống").toString(), 1_000_000);
        assertThat(bot.say(zaloUserId, "ăn trưa 790k")).doesNotContain("ngân sách");
        assertThat(bot.say(zaloUserId, "ăn sáng 10k"))
                .endsWith("\nĂn uống đã dùng 80% ngân sách tháng này, còn 200.000 đ.");
        assertThat(bot.say(zaloUserId, "ăn sáng 10k")).doesNotContain("ngân sách");
        bot.say(zaloUserId, "sửa 5k");
        bot.say(zaloUserId, "hủy");
        assertThat(bot.say(zaloUserId, "hủy")).doesNotContain("ngân sách");
        assertThat(bot.say(zaloUserId, "ăn sáng 15k")).doesNotContain("ngân sách");
        assertThat(bot.say(zaloUserId, "ăn tối 250k")).endsWith("Ăn uống đã vượt ngân sách tháng này 65.000 đ.");
        assertThat(bot.say(zaloUserId, "ăn tối 250k")).doesNotContain("ngân sách");
    }

    @Test
    void aBigEntryOnlyWarnsAboutTheHighestLevel() throws Exception {
        save("null", 100_000);
        assertThat(bot.say(zaloUserId, "ăn trưa 100k"))
                .endsWith("\nTổng chi đã dùng hết ngân sách tháng này.").doesNotContain("80%");
        assertThat(bot.say(zaloUserId, "nhận lương 9tr")).doesNotContain("ngân sách");
    }

    private ResultActions save(String categoryId, long amount) throws Exception {
        return mockMvc.perform(put("/api/budgets").with(as(userId)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"categoryId\": %s, \"amount\": %d}".formatted(categoryId, amount)));
    }

    private ResultActions list() throws Exception {
        return mockMvc.perform(get("/api/budgets").with(as(userId)));
    }

    private Long category(String name) {
        return categoryRepository.findByUserIdOrderById(userId).stream()
                .filter(category -> category.getName().equals(name)).findFirst().map(Category::getId).orElseThrow();
    }
}
