package com.expenseassistant.zalo;

import java.time.Duration;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Sends waiting messages (SYS-02). */
@Component
public class OutboundMessageWorker {

    private static final Logger log = LoggerFactory.getLogger(OutboundMessageWorker.class);

    private final OutboundMessageQueue messageQueue;
    private final ZaloSender zaloSender;

    public OutboundMessageWorker(OutboundMessageQueue messageQueue, ZaloSender zaloSender) {
        this.messageQueue = messageQueue;
        this.zaloSender = zaloSender;
    }

    /** Returns false when no message is ready. */
    @Transactional
    public boolean sendNext() {
        Optional<OutboundMessage> next = messageQueue.lockNext();
        next.ifPresent(this::send);
        return next.isPresent();
    }

    private void send(OutboundMessage message) {
        try {
            zaloSender.send(message.chatId(), message.text());
        } catch (RuntimeException exception) {
            Optional<Duration> delay = RetryPolicy.delayAfter(message.attempt());
            if (delay.isPresent()) {
                messageQueue.retryAfter(message, delay.get());
            } else {
                messageQueue.markFailed(message);
            }
            log.warn("Message {} not sent on attempt {}: {}",
                    message.id(), message.attempt(), exception.getClass().getSimpleName());
            return;
        }
        messageQueue.markSent(message);
    }
}
