package com.expenseassistant.category;

import static com.expenseassistant.SignedIn.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@Import({TestcontainersConfiguration.class, SignedIn.class, BotChat.class})
@SpringBootTest
@AutoConfigureMockMvc
class CategoryApiTests {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private SignedIn signedIn;
    @Autowired
    private BotChat bot;
    @Autowired
    private CategoryRepository categoryRepository;

    private Long userId;

    @BeforeEach
    void setUp() {
        userId = signedIn.newUser();
    }

    @Test
    void createsAndRenames() throws Exception {
        int id = JsonPath.read(create("Thú cưng").andExpect(status().isCreated())
                .andExpect(jsonPath("$.fallback").value(false))
                .andReturn().getResponse().getContentAsString(), "$.id");
        create("Thú cưng").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATEGORY_NAME_EXISTS"));
        create(" ").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION"));

        rename(id, "Mèo").andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Mèo"));
        rename(id, "ăn uống").andExpect(status().isConflict());
        Long otherUser = signedIn.newUser();
        mockMvc.perform(put("/api/categories/" + id).with(as(otherUser))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"x\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void deletesUnusedCategory() throws Exception {
        perform(delete("/api/categories/" + category("Mua sắm").getId())).andExpect(status().isNoContent());
        perform(get("/api/categories")).andExpect(jsonPath("$", hasSize(6)));
        perform(delete("/api/categories/" + category("Khác").getId()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CATEGORY_FALLBACK"));
    }

    @Test
    void movesEntriesAndKeywordsToTheReplacement() throws Exception {
        String zalo = bot.link(userId);
        bot.say(zalo, "ăn trưa 45k");
        String url = "/api/categories/" + category("Ăn uống").getId();
        perform(delete(url)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CATEGORY_IN_USE"));
        perform(delete(url).param("replacementId", category("Lương").getId().toString()))
                .andExpect(status().isBadRequest());
        perform(delete(url).param("replacementId", category("Mua sắm").getId().toString()))
                .andExpect(status().isNoContent());

        perform(get("/api/entries")).andExpect(jsonPath("$.content[0].categoryName").value("Mua sắm"));
        assertThat(bot.say(zalo, "ăn tối 50k")).contains("(Mua sắm,");
    }

    @Test
    void budgetAlsoKeepsACategoryInUse() throws Exception {
        Long id = category("Mua sắm").getId();
        perform(json(put("/api/budgets"), "{\"categoryId\": %d, \"amount\": 100000}".formatted(id)))
                .andExpect(status().isOk());
        perform(delete("/api/categories/" + id)).andExpect(jsonPath("$.code").value("CATEGORY_IN_USE"));
        perform(delete("/api/categories/" + id).param("replacementId", category("Khác").getId().toString()))
                .andExpect(status().isNoContent());
        perform(get("/api/budgets")).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void remembersTheCategoryChosenOnTheWeb() throws Exception {
        String zalo = bot.link(userId);
        assertThat(bot.say(zalo, "đồ mèo 50k")).contains("(Khác,");
        String entry = perform(get("/api/entries")).andReturn().getResponse().getContentAsString();
        perform(json(put("/api/entries/" + JsonPath.read(entry, "$.content[0].id")), """
                {"categoryId": %d, "amount": 50000, "description": "Đồ mèo", "date": "%s", "version": 0}"""
                .formatted(category("Mua sắm").getId(), JsonPath.<String>read(entry, "$.content[0].date"))))
                .andExpect(status().isOk());
        assertThat(bot.say(zalo, "đồ mèo 30k")).contains("(Mua sắm,");
    }

    private ResultActions create(String name) throws Exception {
        return perform(json(post("/api/categories"), "{\"name\": \"" + name + "\", \"type\": \"EXPENSE\"}"));
    }

    private ResultActions rename(int id, String name) throws Exception {
        return perform(json(put("/api/categories/" + id), "{\"name\": \"" + name + "\"}"));
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private ResultActions perform(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.with(as(userId)));
    }

    private Category category(String name) {
        return categoryRepository.findByUserIdOrderById(userId).stream()
                .filter(category -> category.getName().equals(name)).findFirst().orElseThrow();
    }
}
