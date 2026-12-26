package com.expenseassistant.admin;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.annotation.Configuration;

/** Numbers under /actuator/metrics/app.* (NFR-09). */
@Configuration
class QueueMetrics {

    QueueMetrics(MeterRegistry registry, AdminQueries queries) {
        Gauge.builder("app.events.waiting", queries, AdminQueries::countWaitingEvents)
                .description("Received messages that are not processed yet").register(registry);
        Gauge.builder("app.events.failed", queries, AdminQueries::countFailedEvents)
                .description("Messages that wait for the administrator").register(registry);
        Gauge.builder("app.messages.failed", queries, AdminQueries::countFailedMessages)
                .description("Replies that Zalo did not accept").register(registry);
    }
}
