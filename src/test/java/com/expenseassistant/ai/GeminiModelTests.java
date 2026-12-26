package com.expenseassistant.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expenseassistant.common.AppProperties;
import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Runs the real client against a small server that answers like Gemini. */
class GeminiModelTests {

    private final List<String> requests = new CopyOnWriteArrayList<>();
    private HttpServer server;
    private int status = 200;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            requests.add(exchange.getRequestURI() + " "
                    + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] answer = """
                    {"candidates": [{"content": {"role": "model", "parts": [{"text": "{\\"intent\\": \\"UNRELATED\\"}"}]},
                                     "finishReason": "STOP"}],
                     "usageMetadata": {"promptTokenCount": 700, "candidatesTokenCount": 9, "totalTokenCount": 709}}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, answer.length);
            exchange.getResponseBody().write(answer);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void asksForJsonAndReportsTokens() {
        var answer = model().answer("the instructions", "ăn trưa ba chục");
        assertThat(answer.text()).isEqualTo("{\"intent\": \"UNRELATED\"}");
        assertThat(answer.inputTokens()).isEqualTo(700);
        assertThat(answer.outputTokens()).isEqualTo(9);
        assertThat(requests).singleElement().asString()
                .contains("models/test-model:generateContent", "application/json", "the instructions", "ăn trưa ba chục")
                .doesNotContain("functionDeclarations");
    }

    @Test
    void doesNotRepeatAFailedCall() {
        status = 400;
        assertThatThrownBy(() -> model().answer("x", "y")).isInstanceOf(RuntimeException.class);
        assertThat(requests).hasSize(1);
    }

    private GeminiModel model() {
        return new GeminiModel(new AppProperties("", "", "", null, new AppProperties.Ai("key", "test-model",
                "http://127.0.0.1:" + server.getAddress().getPort(), Duration.ZERO)));
    }
}
