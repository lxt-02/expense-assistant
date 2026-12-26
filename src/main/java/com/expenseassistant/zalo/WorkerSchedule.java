package com.expenseassistant.zalo;

import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;

/** Lets the workers empty their queues twice per second. */
@Configuration
@EnableScheduling
@ConditionalOnProperty("app.workers.enabled")
public class WorkerSchedule implements SchedulingConfigurer {

    /** Several, so a message that waits for the AI does not stop the other users (BR-04). */
    private static final int EVENT_WORKERS = 4;
    private static final int MESSAGE_WORKERS = 2;
    private static final Duration PAUSE = Duration.ofMillis(500);

    private final InboundEventWorker eventWorker;
    private final OutboundMessageWorker messageWorker;

    public WorkerSchedule(InboundEventWorker eventWorker, OutboundMessageWorker messageWorker) {
        this.eventWorker = eventWorker;
        this.messageWorker = messageWorker;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        for (int i = 0; i < EVENT_WORKERS; i++) {
            registrar.addFixedDelayTask(this::processEvents, PAUSE);
        }
        for (int i = 0; i < MESSAGE_WORKERS; i++) {
            registrar.addFixedDelayTask(this::sendMessages, PAUSE);
        }
    }

    private void processEvents() {
        while (eventWorker.processNext()) {
            // Continue until no event is ready
        }
    }

    private void sendMessages() {
        while (messageWorker.sendNext()) {
            // Continue until no message is ready
        }
    }
}
