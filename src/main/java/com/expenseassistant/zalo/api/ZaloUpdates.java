package com.expenseassistant.zalo.api;

import com.expenseassistant.zalo.InboundEventQueue;
import com.expenseassistant.zalo.IncomingMessage;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** Stores the text messages of a webhook call or a polling answer; everything else is ignored. */
@Component
class ZaloUpdates {

    private static final Logger log = LoggerFactory.getLogger(ZaloUpdates.class);
    private static final String TEXT_RECEIVED = "message.text.received";
    private static final int MAX_LENGTH = 2000;

    private final InboundEventQueue eventQueue;
    private final Clock clock;

    ZaloUpdates(InboundEventQueue eventQueue, Clock clock) {
        this.eventQueue = eventQueue;
        this.clock = clock;
    }

    /** Accepts one update, a list of updates, or either one inside "result". */
    void store(JsonNode updates) {
        JsonNode content = updates.has("result") ? updates.path("result") : updates;
        List<JsonNode> list = content.isArray() ? List.copyOf(content.values()) : List.of(content);
        for (JsonNode update : list) {
            read(update).ifPresentOrElse(eventQueue::add,
                    () -> log.info("Ignored an update that is not a text message of a person"));
        }
    }

    private Optional<IncomingMessage> read(JsonNode update) {
        JsonNode message = update.path("message");
        String messageId = message.path("message_id").asString("");
        String sender = message.path("from").path("id").asString("");
        String chat = message.path("chat").path("id").asString("");
        String text = message.path("text").asString("").strip();
        // In a group, others would see the ledger
        boolean privateChat = message.path("chat").path("chat_type").asString("PRIVATE").equalsIgnoreCase("PRIVATE");
        if (!update.path("event_name").asString(TEXT_RECEIVED).equals(TEXT_RECEIVED)
                || message.path("from").path("is_bot").asBoolean(false) || !privateChat
                || messageId.isEmpty() || sender.isEmpty() || chat.isEmpty() || text.isEmpty()) {
            return Optional.empty();
        }
        long sentAt = message.path("date").asLong(0);
        return Optional.of(new IncomingMessage(messageId, sender, chat,
                text.length() <= MAX_LENGTH ? text : text.substring(0, MAX_LENGTH),
                sentAt > 0 ? Instant.ofEpochMilli(sentAt) : Instant.now(clock)));
    }
}
