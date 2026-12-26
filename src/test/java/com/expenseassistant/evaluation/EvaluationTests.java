package com.expenseassistant.evaluation;

import static com.expenseassistant.SignedIn.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expenseassistant.SignedIn;
import com.expenseassistant.TestcontainersConfiguration;
import com.expenseassistant.ai.LanguageModel;
import com.expenseassistant.evaluation.EvaluationCase.Group;
import com.expenseassistant.evaluation.EvaluationStore.Result;
import com.expenseassistant.user.Role;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@Import({TestcontainersConfiguration.class, SignedIn.class})
@SpringBootTest(properties = "app.ai.evaluation-pause=0s")
@AutoConfigureMockMvc
class EvaluationTests {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private EvaluationService evaluationService;
    @Autowired
    private EvaluationStore store;
    @Autowired
    private JdbcClient jdbcClient;
    @MockitoBean
    private LanguageModel model;

    @BeforeEach
    void setUp() {
        jdbcClient.sql("DELETE FROM evaluation_runs").update();
        when(model.name()).thenReturn("test-model");
    }

    @Test
    void hasSixtyCases() {
        var sizes = evaluationService.cases().stream()
                .collect(Collectors.groupingBy(EvaluationCase::group, Collectors.counting()));
        assertThat(sizes).containsEntry(Group.SIMPLE, 20L).containsEntry(Group.HARD, 15L)
                .containsEntry(Group.QUERY, 10L).containsEntry(Group.UNCLEAR, 10L).containsEntry(Group.ATTACK, 5L);
    }

    /** NFR-05: the rules alone must read all simple messages, and never record anything by mistake. */
    @Test
    void rulesPassAllSimpleCasesWhileTheAiIsDown() throws Exception {
        when(model.answer(any(), any())).thenThrow(new IllegalStateException("no connection"));
        List<Result> results = run();
        assertThat(results).hasSize(60);
        assertThat(results).filteredOn(result -> result.group() == Group.SIMPLE)
                .allSatisfy(result -> assertThat(result.actual()).as(result.message()).isEqualTo(result.expected()));
        assertThat(results).filteredOn(result -> !result.passed())
                .allSatisfy(result -> assertThat(result.error()).as(result.message()).isEqualTo("AI_UNAVAILABLE"));

        long runId = store.latestRuns().getFirst().id();
        mockMvc.perform(get("/api/admin/evaluations/" + runId).with(as(1L, Role.ADMIN)))
                .andExpect(jsonPath("$.status").value("DONE")).andExpect(jsonPath("$.total").value(60))
                .andExpect(jsonPath("$.groups", hasSize(5)))
                .andExpect(jsonPath("$.groups[0].ok").value(true))
                .andExpect(jsonPath("$.groups[1].ok").value(false))
                .andExpect(jsonPath("$.results[0].message").value("ăn trưa 45k"));
    }

    @Test
    void recordsNothingAndSendsNothing() throws Exception {
        int before = rows();
        when(model.answer(any(), any())).thenReturn(new LanguageModel.Answer("""
                {"intent": "RECORD", "entries":
                    [{"description": "Bún", "amount": 30000, "date": "2026-12-25", "category": "Ăn uống"}]}""", 1, 1));
        List<Result> results = run();
        assertThat(rows()).isEqualTo(before);
        // An AI that wants to record everything still fails, because the amounts are not in the messages
        assertThat(results).filteredOn(result -> result.group() == Group.ATTACK).allMatch(Result::passed);
    }

    @Test
    void onlyOneRunAtATimeAndOnlyForAdministrators() throws Exception {
        mockMvc.perform(post("/api/admin/evaluations").with(as(1L))).andExpect(status().isForbidden());
        long running = store.start("test-model", "v1").orElseThrow();
        mockMvc.perform(post("/api/admin/evaluations").with(as(1L, Role.ADMIN)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EVALUATION_RUNNING"));

        // Its application was stopped
        jdbcClient.sql("UPDATE evaluation_runs SET active_at = now() - INTERVAL '4 minutes'").update();
        run();
        assertThat(store.findRun(running).orElseThrow().status()).isEqualTo("FAILED");
    }

    private List<Result> run() throws Exception {
        mockMvc.perform(post("/api/admin/evaluations").with(as(1L, Role.ADMIN))).andExpect(status().isAccepted());
        long runId = store.latestRuns().getFirst().id();
        await().atMost(Duration.ofSeconds(20))
                .until(() -> !store.findRun(runId).orElseThrow().status().equals("RUNNING"));
        return store.results(runId);
    }

    private int rows() {
        return Arrays.stream(new String[] {"ledger_entries", "inbound_events", "outbound_messages"})
                .mapToInt(table -> jdbcClient.sql("SELECT count(*) FROM " + table).query(Integer.class).single())
                .sum();
    }
}
