package com.expenseassistant.zalo;

import com.expenseassistant.conversation.MessageHandler;
import java.time.Duration;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Processes stored messages (SYS-01). Logs never contain the text or amounts of a message. */
@Component
public class InboundEventWorker {

    private static final Logger log = LoggerFactory.getLogger(InboundEventWorker.class);

    private final InboundEventQueue eventQueue;
    private final OutboundMessageQueue messageQueue;
    private final MessageHandler messageHandler;
    private final TransactionTemplate transaction;

    public InboundEventWorker(InboundEventQueue eventQueue, OutboundMessageQueue messageQueue,
            MessageHandler messageHandler, TransactionTemplate transaction) {
        this.eventQueue = eventQueue;
        this.messageQueue = messageQueue;
        this.messageHandler = messageHandler;
        this.transaction = transaction;
    }

    /** Returns false when no event is ready. */
    public boolean processNext() {
        Optional<InboundEvent> next = eventQueue.claimNext();
        next.ifPresent(this::process);
        return next.isPresent();
    }

    void process(InboundEvent event) {
        try {
            // The entries, the reply and the event status are saved together or not at all
            transaction.executeWithoutResult(status -> {
                if (!eventQueue.markDone(event)) {
                    log.info("Event {} was taken over by another worker", event.id());
                    return;
                }
                messageQueue.addReply(event, messageHandler.handle(event));
            });
        } catch (RuntimeException exception) {
            // Only the type: the message of a database error can contain user data
            String errorType = exception.getClass().getSimpleName();
            Optional<Duration> delay = RetryPolicy.delayAfter(event.attempt());
            if (delay.isPresent()) {
                eventQueue.retryAfter(event, delay.get(), errorType);
            } else {
                eventQueue.markFailed(event, errorType);
            }
            log.warn("Event {} failed on attempt {}: {}", event.id(), event.attempt(), errorType);
        }
    }
}
