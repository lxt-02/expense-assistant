package com.expenseassistant.zalo;

import com.expenseassistant.conversation.ReplyWriter;
import java.time.Duration;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Processes stored messages (SYS-01). Logs never contain the text or amounts of a message. */
@Component
public class InboundEventWorker {

    private static final Logger log = LoggerFactory.getLogger(InboundEventWorker.class);

    private final InboundEventQueue eventQueue;
    private final OutboundMessageQueue messageQueue;
    private final ReplyWriter replyWriter;

    public InboundEventWorker(InboundEventQueue eventQueue, OutboundMessageQueue messageQueue,
            ReplyWriter replyWriter) {
        this.eventQueue = eventQueue;
        this.messageQueue = messageQueue;
        this.replyWriter = replyWriter;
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
            boolean done = replyWriter.handle(event,
                    () -> eventQueue.markDone(event), reply -> messageQueue.addReply(event, reply));
            log.info("Event {} {}", event.traceId(), done ? "done" : "was taken over by another worker");
        } catch (RuntimeException exception) {
            // Only the type: the message of a database error can contain user data
            String errorType = exception.getClass().getSimpleName();
            Optional<Duration> delay = RetryPolicy.delayAfter(event.attempt());
            if (delay.isPresent()) {
                eventQueue.retryAfter(event, delay.get(), errorType);
            } else {
                eventQueue.markFailed(event, errorType);
            }
            log.warn("Event {} failed on attempt {}: {}", event.traceId(), event.attempt(), errorType);
        }
    }
}
