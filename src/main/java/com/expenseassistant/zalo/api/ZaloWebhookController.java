package com.expenseassistant.zalo.api;

import com.expenseassistant.common.ApiException;
import com.expenseassistant.common.AppProperties;
import com.expenseassistant.common.SecretTokens;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Called by Zalo for every message. Only stores it, so the answer is fast (NFR-01). */
@RestController
@ConditionalOnProperty(name = "app.zalo.mode", havingValue = "webhook")
class ZaloWebhookController {

    private static final Logger log = LoggerFactory.getLogger(ZaloWebhookController.class);
    private static final int MIN_SECRET_LENGTH = 8;

    private final AppProperties.Zalo properties;
    private final ZaloApi zaloApi;
    private final ZaloUpdates updates;
    private final JsonMapper jsonMapper;

    ZaloWebhookController(AppProperties properties, ZaloApi zaloApi, ZaloUpdates updates, JsonMapper jsonMapper) {
        this.properties = properties.zalo();
        this.zaloApi = zaloApi;
        this.updates = updates;
        this.jsonMapper = jsonMapper;
        String secret = this.properties.webhookSecret();
        if (secret == null || secret.length() < MIN_SECRET_LENGTH) {
            throw new IllegalStateException("Set ZALO_WEBHOOK_SECRET to at least 8 characters");
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    void register() {
        if (!StringUtils.hasText(properties.webhookUrl())) {
            return;
        }
        try {
            zaloApi.setWebhook(properties.webhookUrl(), properties.webhookSecret());
            log.info("Webhook registered at Zalo");
        } catch (ZaloApiException exception) {
            log.error("Webhook not registered: {}", exception.getMessage());
        }
    }

    @PostMapping("/webhooks/zalo")
    void receive(@RequestHeader(name = "X-Bot-Api-Secret-Token", defaultValue = "") String secret,
            @RequestBody byte[] body) {
        if (!SecretTokens.equal(properties.webhookSecret(), secret)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Wrong secret");
        }
        try {
            updates.store(jsonMapper.readTree(body));
        } catch (JacksonException exception) {
            // Zalo would only send the same again
            log.warn("Ignored an unreadable webhook call");
        }
    }
}
