package com.expenseassistant.zalo;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/** Lets the workers empty their queues twice per second. */
@Configuration
@EnableScheduling
@ConditionalOnProperty("app.workers.enabled")
public class WorkerSchedule {

    private final InboundEventWorker eventWorker;
    private final OutboundMessageWorker messageWorker;

    public WorkerSchedule(InboundEventWorker eventWorker, OutboundMessageWorker messageWorker) {
        this.eventWorker = eventWorker;
        this.messageWorker = messageWorker;
    }

    @Scheduled(fixedDelay = 500)
    void processEvents() {
        while (eventWorker.processNext()) {
            // Continue until no event is ready
        }
    }

    @Scheduled(fixedDelay = 500)
    void sendMessages() {
        while (messageWorker.sendNext()) {
            // Continue until no message is ready
        }
    }
}
