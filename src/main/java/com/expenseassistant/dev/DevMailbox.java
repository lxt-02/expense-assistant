package com.expenseassistant.dev;

import com.expenseassistant.account.Mail;
import com.expenseassistant.account.Mailer;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Keeps emails in memory instead of sending them, unless a mail server is configured. */
@RestController
@Profile("dev")
@ConditionalOnProperty(name = "spring.mail.host", matchIfMissing = true, havingValue = "false")
public class DevMailbox implements Mailer {

    private static final int MAX_MAILS = 100;

    public record ReceivedMail(String to, String subject, String text, Instant sentAt) {
    }

    private final List<ReceivedMail> mails = new CopyOnWriteArrayList<>();

    @Override
    public void send(Mail mail) {
        mails.addFirst(new ReceivedMail(mail.to(), mail.subject(), mail.text(), Instant.now()));
        if (mails.size() > MAX_MAILS) {
            mails.removeLast();
        }
    }

    /** Newest first. */
    @GetMapping("/dev/mails")
    public List<ReceivedMail> list() {
        return mails;
    }
}
