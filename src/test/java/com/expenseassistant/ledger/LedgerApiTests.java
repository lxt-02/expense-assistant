package com.expenseassistant.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expenseassistant.TestcontainersConfiguration;
import com.expenseassistant.category.Category;
import com.expenseassistant.category.CategoryRepository;
import com.expenseassistant.category.DefaultCategories;
import com.expenseassistant.category.EntryType;
import com.expenseassistant.user.CurrentUser;
import com.expenseassistant.user.User;
import com.expenseassistant.user.UserRepository;
import java.time.Clock;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class LedgerApiTests {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private LedgerEntryRepository entryRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private CurrentUser currentUser;
    @Autowired
    private Clock clock;

    private LocalDate today;
    private Category food;
    private Category salary;

    @BeforeEach
    void setUp() {
        today = LocalDate.now(clock);
        food = category(currentUser.id(), "Ăn uống");
        salary = category(currentUser.id(), "Lương");
    }

    @Test
    void createsEntryWithTypeOfCategory() throws Exception {
        create(food.getId(), "45000", "Ăn trưa", today)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("EXPENSE"))
                .andExpect(jsonPath("$.amount").value(45000))
                .andExpect(jsonPath("$.date").value(today.toString()))
                .andExpect(jsonPath("$.categoryName").value("Ăn uống"))
                .andExpect(jsonPath("$.version").value(0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-5", "10000000001", "45000.9", "null"})
    void rejectsInvalidAmount(String amount) throws Exception {
        create(food.getId(), amount, "Ăn trưa", today).andExpect(status().isBadRequest());
    }

    @Test
    void acceptsLimitsOfAmountAndDate() throws Exception {
        create(food.getId(), "1", "Min", today.minusYears(1)).andExpect(status().isCreated());
        create(food.getId(), "10000000000", "Max", today).andExpect(status().isCreated());
    }

    @Test
    void rejectsDateOutsideTheLastYear() throws Exception {
        create(food.getId(), "45000", "Ăn trưa", today.plusDays(1)).andExpect(status().isBadRequest());
        create(food.getId(), "45000", "Ăn trưa", today.minusYears(1).minusDays(1)).andExpect(status().isBadRequest());
    }

    @Test
    void rejectsBlankDescription() throws Exception {
        create(food.getId(), "45000", " ", today).andExpect(status().isBadRequest());
    }

    @Test
    void listsNewestFirstAndFilters() throws Exception {
        save(food, 1000, today.minusDays(2));
        save(food, 2000, today);
        save(salary, 3000, today.minusDays(1));

        mockMvc.perform(get("/api/entries"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(3)))
                .andExpect(jsonPath("$.content[0].amount").value(2000))
                .andExpect(jsonPath("$.content[2].amount").value(1000))
                .andExpect(jsonPath("$.page.totalElements").value(3));
        mockMvc.perform(get("/api/entries").param("type", "INCOME"))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].amount").value(3000));
        mockMvc.perform(get("/api/entries").param("categoryId", food.getId().toString()))
                .andExpect(jsonPath("$.content", hasSize(2)));
        mockMvc.perform(get("/api/entries")
                        .param("from", today.minusDays(2).toString())
                        .param("to", today.minusDays(1).toString()))
                .andExpect(jsonPath("$.content", hasSize(2)));
        mockMvc.perform(get("/api/entries").param("size", "101")).andExpect(status().isBadRequest());
    }

    @Test
    void updatesEntryAndRefusesOldVersion() throws Exception {
        LedgerEntry entry = save(food, 45000, today);

        update(entry.getId(), salary.getId(), 50000, 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(50000))
                .andExpect(jsonPath("$.type").value("INCOME"))
                .andExpect(jsonPath("$.version").value(1));
        update(entry.getId(), food.getId(), 60000, 0).andExpect(status().isConflict());
        assertThat(entryRepository.findById(entry.getId()).orElseThrow().getAmount()).isEqualTo(50000);
    }

    @Test
    void cancelledEntryLeavesTheListAndCannotChange() throws Exception {
        LedgerEntry entry = save(food, 45000, today);

        mockMvc.perform(delete("/api/entries/{id}", entry.getId())).andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/entries/{id}", entry.getId())).andExpect(status().isNoContent());

        mockMvc.perform(get("/api/entries")).andExpect(jsonPath("$.content", hasSize(0)));
        mockMvc.perform(get("/api/entries/{id}", entry.getId()))
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        update(entry.getId(), food.getId(), 50000, entry.getVersion()).andExpect(status().isConflict());
    }

    @Test
    void hidesDataOfOtherUsers() throws Exception {
        Long otherUserId = userRepository.saveAndFlush(new User("other@example.com", "hash")).getId();
        categoryRepository.saveAllAndFlush(DefaultCategories.forUser(otherUserId));
        Category otherFood = category(otherUserId, "Ăn uống");
        LedgerEntry otherEntry = save(otherFood, 45000, today);

        mockMvc.perform(get("/api/entries/{id}", otherEntry.getId())).andExpect(status().isNotFound());
        update(otherEntry.getId(), food.getId(), 1, 0).andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/entries/{id}", otherEntry.getId())).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/entries")).andExpect(jsonPath("$.content", hasSize(0)));
        create(otherFood.getId(), "45000", "Ăn trưa", today).andExpect(status().isBadRequest());
    }

    @Test
    void listsDefaultCategories() throws Exception {
        mockMvc.perform(get("/api/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(7)))
                .andExpect(jsonPath("$[0].name").value("Ăn uống"))
                .andExpect(jsonPath("$[0].type").value(EntryType.EXPENSE.name()));
    }

    private Category category(Long userId, String name) {
        return categoryRepository.findByUserIdOrderById(userId).stream()
                .filter(category -> category.getName().equals(name))
                .findFirst()
                .orElseThrow();
    }

    private LedgerEntry save(Category category, long amount, LocalDate date) {
        return entryRepository.saveAndFlush(new LedgerEntry(category, amount, "Test", date));
    }

    private ResultActions create(Long categoryId, String amount, String description, LocalDate date) throws Exception {
        return mockMvc.perform(post("/api/entries")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"categoryId": %d, "amount": %s, "description": "%s", "date": "%s"}
                        """.formatted(categoryId, amount, description, date)));
    }

    private ResultActions update(Long id, Long categoryId, long amount, long version) throws Exception {
        return mockMvc.perform(put("/api/entries/{id}", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"categoryId": %d, "amount": %d, "description": "Edited", "date": "%s", "version": %d}
                        """.formatted(categoryId, amount, today, version)));
    }
}
