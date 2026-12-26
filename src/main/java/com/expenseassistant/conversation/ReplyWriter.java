package com.expenseassistant.conversation;

import com.expenseassistant.ai.AiMessageReader;
import com.expenseassistant.parser.Reading;
import com.expenseassistant.zalo.InboundEvent;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Handles a message in one transaction, and in a second one if the AI had to be asked. */
@Service
public class ReplyWriter {

    /** Something that must be saved together with the entries. */
    @FunctionalInterface
    public interface Claim {

        /** Returns false if another worker has taken over the message. */
        boolean finish();
    }

    private final MessageHandler messageHandler;
    private final AiMessageReader aiReader;
    private final TransactionTemplate transaction;

    public ReplyWriter(MessageHandler messageHandler, AiMessageReader aiReader, TransactionTemplate transaction) {
        this.messageHandler = messageHandler;
        this.aiReader = aiReader;
        this.transaction = transaction;
    }

    /** Returns false when nothing was done, because the claim is lost. */
    public boolean handle(InboundEvent event, Claim claim, Consumer<String> saveReply) {
        try {
            return handle(event, null, claim, saveReply);
        } catch (AiNeededException needed) {
            Reading reading = aiReader
                    .read(needed.userId(), event.content(), needed.messageDate(), needed.categories())
                    .orElse(new Reading.NotUnderstood());
            return handle(event, reading, claim, saveReply);
        }
    }

    private boolean handle(InboundEvent event, Reading aiReading, Claim claim, Consumer<String> saveReply) {
        return Boolean.TRUE.equals(transaction.execute(status -> {
            if (!claim.finish()) {
                return false;
            }
            saveReply.accept(messageHandler.handle(event, aiReading));
            return true;
        }));
    }
}
