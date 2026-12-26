package com.expenseassistant.zalo.api;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Fetches new messages, for computers that Zalo cannot reach. */
@Component
@ConditionalOnProperty(name = "app.zalo.mode", havingValue = "polling")
class ZaloPoller {

    private static final Logger log = LoggerFactory.getLogger(ZaloPoller.class);
    private static final long PAUSE_AFTER_ERROR = 5_000;

    private final ZaloApi zaloApi;
    private final ZaloUpdates updates;
    private boolean webhookRemoved;

    ZaloPoller(ZaloApi zaloApi, ZaloUpdates updates) {
        this.zaloApi = zaloApi;
        this.updates = updates;
    }

    @Scheduled(fixedDelay = 100)
    void poll() throws InterruptedException {
        try {
            if (!webhookRemoved) {
                // Zalo does not answer getUpdates while a webhook is set
                zaloApi.deleteWebhook();
                webhookRemoved = true;
                log.info("Waiting for messages from Zalo");
            }
            updates.store(zaloApi.getUpdates());
        } catch (ZaloApiException exception) {
            log.warn("Zalo: {}", exception.getMessage());
            Thread.sleep(PAUSE_AFTER_ERROR);
        }
    }
}
