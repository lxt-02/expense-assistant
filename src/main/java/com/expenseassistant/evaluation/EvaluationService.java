package com.expenseassistant.evaluation;

import com.expenseassistant.ai.AiMessageReader;
import com.expenseassistant.category.Category;
import com.expenseassistant.category.DefaultCategories;
import com.expenseassistant.common.ApiException;
import com.expenseassistant.common.AppProperties;
import com.expenseassistant.evaluation.EvaluationCase.Group;
import com.expenseassistant.evaluation.EvaluationStore.Result;
import com.expenseassistant.parser.Reading;
import com.expenseassistant.parser.RuleReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads 60 sample messages like real ones and compares the results (UC-12). It never touches
 * the ledger or the message queue.
 */
@Service
class EvaluationService {

    /** The right answers of "hôm qua" and "tháng này" belong to this Friday. */
    static final LocalDate MESSAGE_DATE = LocalDate.of(2026, 12, 25);
    private static final Logger log = LoggerFactory.getLogger(EvaluationService.class);
    private static final String RULES_ONLY = "rules-only";

    private final EvaluationStore store;
    private final RuleReader ruleReader;
    private final AiMessageReader aiReader;
    private final TaskExecutor taskExecutor;
    private final Duration pause;
    private final List<EvaluationCase> cases;
    private final List<Category> categories = DefaultCategories.forUser(null);

    EvaluationService(EvaluationStore store, RuleReader ruleReader, AiMessageReader aiReader,
            TaskExecutor applicationTaskExecutor, AppProperties properties, JsonMapper jsonMapper) {
        this.store = store;
        this.ruleReader = ruleReader;
        this.aiReader = aiReader;
        this.taskExecutor = applicationTaskExecutor;
        this.pause = properties.ai().evaluationPause();
        this.cases = loadCases(jsonMapper);
    }

    /** Returns at once; the run continues in the background. */
    long start() {
        long runId = store.start(aiReader.modelName().orElse(RULES_ONLY), AiMessageReader.PROMPT_VERSION)
                .orElseThrow(() -> ApiException.conflict("EVALUATION_RUNNING", "An evaluation is running"));
        taskExecutor.execute(() -> run(runId));
        return runId;
    }

    List<EvaluationCase> cases() {
        return cases;
    }

    private void run(long runId) {
        boolean successful = false;
        try {
            boolean usedAi = false;
            for (EvaluationCase evaluationCase : cases) {
                if (usedAi) {
                    Thread.sleep(pause);
                }
                Result result = evaluate(evaluationCase);
                store.add(runId, result);
                usedAi = result.usedAi();
            }
            successful = true;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException exception) {
            log.error("Evaluation {} stopped: {}", runId, exception.getClass().getSimpleName());
        } finally {
            store.finish(runId, successful);
        }
    }

    private Result evaluate(EvaluationCase sample) {
        long start = System.nanoTime();
        Reading reading = ruleReader.read(sample.message(), MESSAGE_DATE, categories);
        boolean useAi = reading.isIncomplete() && aiReader.isEnabled();
        String error = null;
        if (useAi) {
            Optional<Reading> answer = aiReader.read(null, sample.message(), MESSAGE_DATE, categories);
            if (answer.isPresent()) {
                reading = answer.get();
            } else {
                error = "AI_UNAVAILABLE";
            }
        }
        long latency = (System.nanoTime() - start) / 1_000_000;
        String actual = error == null ? ReadingText.of(reading) : null;
        return new Result(sample.no(), sample.group(), sample.message(), sample.expected(), actual,
                sample.expected().equals(actual), useAi, latency, error);
    }

    static boolean isGroupOk(Group group, long passed) {
        return passed >= group.required();
    }

    private static List<EvaluationCase> loadCases(JsonMapper jsonMapper) {
        try (InputStream file = new ClassPathResource("evaluation/cases.json").getInputStream()) {
            return List.of(jsonMapper.readValue(file, EvaluationCase[].class));
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
