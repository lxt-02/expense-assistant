package com.expenseassistant.ai;

import com.expenseassistant.common.AppProperties;
import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Gemini through Spring AI. Without an API key the bot works with the rules only. */
@Component
@ConditionalOnExpression("!'${app.ai.api-key:}'.isBlank()")
class GeminiModel implements LanguageModel {

    /** A person is waiting for the reply (NFR-02). */
    private static final int TIMEOUT_MILLIS = 8_000;
    private static final int MAX_OUTPUT_TOKENS = 2_000;

    private final String name;
    private final GoogleGenAiChatModel chatModel;

    GeminiModel(AppProperties properties) {
        AppProperties.Ai ai = properties.ai();
        this.name = ai.model();
        HttpOptions.Builder http = HttpOptions.builder().timeout(TIMEOUT_MILLIS);
        if (StringUtils.hasText(ai.baseUrl())) {
            http.baseUrl(ai.baseUrl());
        }
        this.chatModel = GoogleGenAiChatModel.builder()
                .genAiClient(Client.builder().apiKey(ai.apiKey().strip()).httpOptions(http.build()).build())
                .options(GoogleGenAiChatOptions.builder()
                        .model(name)
                        .temperature(0.0)
                        .maxOutputTokens(MAX_OUTPUT_TOKENS)
                        .responseMimeType("application/json")
                        .build())
                // Trying again is decided by AiMessageReader, where every call is counted
                .retryTemplate(new RetryTemplate(RetryPolicy.withMaxRetries(0)))
                .build();
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public Answer answer(String instructions, String message) {
        ChatResponse response = chatModel.call(
                new Prompt(new SystemMessage(instructions), new UserMessage(message)));
        String text = response.getResult() == null ? null : response.getResult().getOutput().getText();
        var usage = response.getMetadata().getUsage();
        return new Answer(text == null ? "" : text, usage.getPromptTokens(), usage.getCompletionTokens());
    }
}
