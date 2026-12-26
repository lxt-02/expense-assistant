package com.expenseassistant.common;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app")
public record AppProperties(String webUrl, String mailFrom, String adminEmail, Zalo zalo, Ai ai) {

    /**
     * Without {@code apiKey} the AI is off. {@code baseUrl} is only for tests, {@code evaluationPause}
     * is the time between two AI calls of an evaluation.
     */
    public record Ai(String apiKey, String model, String baseUrl, Duration evaluationPause) {

        @Override
        public String toString() {
            return "Ai[model=" + model + "]";
        }
    }

    /**
     * {@code botToken} is needed for polling and webhook, {@code webhookSecret} for webhook. With a
     * {@code webhookUrl} the application registers its webhook itself.
     */
    public record Zalo(ZaloMode mode, String botName, String botUrl, String apiUrl, String botToken,
            String webhookSecret, String webhookUrl) {

        /** Without the secrets, in case the properties are ever logged. */
        @Override
        public String toString() {
            return "Zalo[mode=" + mode + "]";
        }
    }

    public enum ZaloMode {
        /** Nothing leaves this computer. */
        SIMULATOR,
        /** Asks Zalo for new messages, so no public address is needed. */
        POLLING,
        /** Zalo calls POST /webhooks/zalo. */
        WEBHOOK
    }
}
