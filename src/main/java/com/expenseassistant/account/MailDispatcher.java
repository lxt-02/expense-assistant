package com.expenseassistant.account;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** Sends in the background, so the response time does not tell whether an account exists. */
@Component
class MailDispatcher {

    private static final Logger log = LoggerFactory.getLogger(MailDispatcher.class);

    private final Mailer mailer;

    MailDispatcher(Mailer mailer) {
        this.mailer = mailer;
    }

    @Async
    @TransactionalEventListener
    public void send(Mail mail) {
        try {
            mailer.send(mail);
        } catch (RuntimeException exception) {
            // Without address and text: both are private
            log.error("Email not sent: {}", exception.getClass().getSimpleName());
        }
    }
}
