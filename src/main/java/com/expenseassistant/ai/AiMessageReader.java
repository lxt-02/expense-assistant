package com.expenseassistant.ai;

import com.expenseassistant.ai.AiCallLog.Outcome;
import com.expenseassistant.ai.LanguageModel.Answer;
import com.expenseassistant.category.Category;
import com.expenseassistant.category.EntryType;
import com.expenseassistant.parser.Reading;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Reads the messages that the rules do not understand (SRS 7.2). Must not run inside a transaction. */
@Component
public class AiMessageReader {

    /** Changes together with the prompt file, so results of different prompts can be compared. */
    public static final String PROMPT_VERSION = "v1";

    private static final Logger log = LoggerFactory.getLogger(AiMessageReader.class);
    /** One more call when the JSON is wrong (AI-04). */
    private static final int MAX_CALLS = 2;

    private final Optional<LanguageModel> model;
    private final AiCallLog callLog;
    private final AiAnswerChecker checker;
    private final JsonMapper jsonMapper;
    private final String promptTemplate;

    AiMessageReader(ObjectProvider<LanguageModel> model, AiCallLog callLog, AiAnswerChecker checker,
            JsonMapper jsonMapper) {
        this.model = Optional.ofNullable(model.getIfAvailable());
        this.callLog = callLog;
        this.checker = checker;
        this.jsonMapper = jsonMapper;
        this.promptTemplate = loadPrompt();
    }

    public boolean isEnabled() {
        return model.isPresent();
    }

    public Optional<String> modelName() {
        return model.map(LanguageModel::name);
    }

    /**
     * Empty when the AI is off, over its limit or not working.
     *
     * @param userId counts the calls of this user; null for the evaluation
     */
    public Optional<Reading> read(Long userId, String message, LocalDate today, List<Category> categories) {
        if (model.isEmpty()) {
            return Optional.empty();
        }
        String prompt = prompt(today, categories);
        for (int call = 1; call <= MAX_CALLS; call++) {
            OptionalLong callId = callLog.start(userId, model.get().name(), PROMPT_VERSION);
            if (callId.isEmpty()) {
                log.warn("AI not used, because a daily limit is reached");
                return Optional.empty();
            }
            long start = System.nanoTime();
            Answer answer;
            try {
                answer = model.get().answer(prompt, PersonalData.mask(message));
            } catch (RuntimeException exception) {
                callLog.finish(callId.getAsLong(), Outcome.ERROR, millisSince(start), null);
                // Only the type: the message can contain the request
                log.warn("AI call {} failed: {}", callId.getAsLong(), exception.getClass().getSimpleName());
                return Optional.empty();
            }
            long latency = millisSince(start);
            try {
                Reading reading = checker.check(parse(answer.text()), message, today, categories);
                callLog.finish(callId.getAsLong(), Outcome.OK, latency, answer);
                return Optional.of(reading);
            } catch (JacksonException | IllegalArgumentException exception) {
                callLog.finish(callId.getAsLong(), Outcome.BAD_JSON, latency, answer);
                log.warn("AI call {} returned a wrong structure", callId.getAsLong());
            }
        }
        return Optional.empty();
    }

    private AiAnswer parse(String text) {
        String json = text.strip().replaceFirst("^```(?:json)?", "").replaceFirst("```$", "");
        AiAnswer answer = jsonMapper.readValue(json, AiAnswer.class);
        if (answer == null) {
            throw new IllegalArgumentException("Empty answer");
        }
        return answer;
    }

    private String prompt(LocalDate today, List<Category> categories) {
        String weekday = today.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
        String names = categories.stream()
                .map(category -> "- %s (%s)".formatted(category.getName(),
                        category.getType() == EntryType.EXPENSE ? "expense" : "income"))
                .collect(Collectors.joining("\n"));
        return promptTemplate
                .replace("{today}", weekday + ", " + today)
                .replace("{date}", today.toString())
                .replace("{categories}", names);
    }

    private static long millisSince(long start) {
        return (System.nanoTime() - start) / 1_000_000;
    }

    private static String loadPrompt() {
        try {
            return new ClassPathResource("prompts/read-message-" + PROMPT_VERSION + ".txt")
                    .getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
