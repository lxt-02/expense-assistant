package com.expenseassistant.zalo.api;

import com.expenseassistant.common.AppProperties;
import com.expenseassistant.zalo.MessageRefusedException;
import com.expenseassistant.zalo.ZaloSender;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The Zalo Bot API. The token is part of every address, so errors never contain the address. */
@Component
@ConditionalOnExpression("'${app.zalo.mode}'.toLowerCase() != 'simulator'")
class ZaloApi implements ZaloSender {

    private static final int POLL_SECONDS = 30;
    /** Zalo reports "no new message" like this. */
    private static final int TIMEOUT = 408;
    /** Wrong receiver, blocked bot or invalid text: sending the same again cannot work. */
    private static final Set<Integer> REFUSED = Set.of(400, 403, 404);

    private final RestClient client;
    private final JsonMapper jsonMapper;

    ZaloApi(AppProperties properties, JsonMapper jsonMapper) {
        AppProperties.Zalo zalo = properties.zalo();
        if (!StringUtils.hasText(zalo.botToken())) {
            throw new IllegalStateException("Set ZALO_BOT_TOKEN, or use app.zalo.mode=simulator");
        }
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory();
        requests.setReadTimeout(Duration.ofSeconds(POLL_SECONDS + 10));
        this.client = RestClient.builder()
                .baseUrl(zalo.apiUrl() + "/bot" + zalo.botToken().strip())
                .requestFactory(requests)
                .build();
        this.jsonMapper = jsonMapper;
    }

    @Override
    public void send(String chatId, String text) {
        try {
            call("sendMessage", Map.of("chat_id", chatId, "text", text));
        } catch (ZaloApiException exception) {
            if (REFUSED.contains(exception.getCode())) {
                throw new MessageRefusedException(exception.getMessage());
            }
            throw exception;
        }
    }

    /** Waits up to 30 seconds. The result is empty when no message arrived. */
    JsonNode getUpdates() {
        try {
            return call("getUpdates", Map.of("timeout", String.valueOf(POLL_SECONDS)));
        } catch (ZaloApiException exception) {
            if (exception.getCode() == TIMEOUT) {
                return jsonMapper.createArrayNode();
            }
            throw exception;
        }
    }

    void setWebhook(String url, String secret) {
        call("setWebhook", Map.of("url", url, "secret_token", secret));
    }

    void deleteWebhook() {
        call("deleteWebhook", Map.of());
    }

    private JsonNode call(String method, Map<String, String> parameters) {
        record Response(int status, byte[] body) {
        }
        Response response;
        try {
            response = client.post()
                    .uri("/" + method)
                    .contentType(MediaType.APPLICATION_JSON)
                    // As bytes, so the request has a length and is not sent in chunks
                    .body(jsonMapper.writeValueAsBytes(parameters))
                    .exchange((request, reply) ->
                            new Response(reply.getStatusCode().value(), reply.getBody().readAllBytes()));
        } catch (RestClientException exception) {
            // Without the cause, because its message contains the address
            throw new ZaloApiException(0, method + " got no answer");
        }
        JsonNode body;
        try {
            body = jsonMapper.readTree(response.body());
        } catch (JacksonException exception) {
            throw new ZaloApiException(response.status(), method + " got an unreadable answer");
        }
        if (response.status() >= 400 || !body.path("ok").asBoolean(false)) {
            int code = body.path("error_code").asInt(response.status());
            throw new ZaloApiException(code, method + " failed with code " + code);
        }
        return body.path("result");
    }
}
