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
    private final MessageQuota quota;

    public OutboundMessageWorker(OutboundMessageQueue messageQueue, ZaloSender zaloSender, MessageQuota quota) {
        this.messageQueue = messageQueue;
        this.zaloSender = zaloSender;
        this.quota = quota;
    }

    /** Returns false when no message is ready. */
    @Transactional
    public boolean sendNext() {
        Optional<OutboundMessage> next = messageQueue.lockNext();
        next.ifPresent(this::send);
        return next.isPresent();
    }

    private void send(OutboundMessage message) {
        if (!(message.report() ? quota.allowsReports() : quota.allowsReplies())) {
            messageQueue.markSkipped(message);
            log.warn("Message {} skipped, because the limit of this month is reached", message.traceId());
            return;
        }
        try {
            zaloSender.send(message.chatId(), message.text());
        } catch (MessageRefusedException exception) {
            messageQueue.markFailed(message);
            log.warn("Message {} refused by Zalo", message.traceId());
            return;
        } catch (RuntimeException exception) {
            Optional<Duration> delay = RetryPolicy.delayAfter(message.attempt());
            if (delay.isPresent()) {
                messageQueue.retryAfter(message, delay.get());
            } else {
                messageQueue.markFailed(message);
            }
            log.warn("Message {} not sent on attempt {}: {}",
                    message.traceId(), message.attempt(), exception.getClass().getSimpleName());
            return;
        }
        messageQueue.markSent(message);
        quota.countSent();
        log.info("Message {} sent", message.traceId());
    }
}
