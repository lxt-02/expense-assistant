package com.expenseassistant;

import com.expenseassistant.zalo.InboundEventQueue;
import com.expenseassistant.zalo.InboundEventWorker;
import com.expenseassistant.zalo.IncomingMessage;
import com.expenseassistant.zalo.ZaloLink;
import com.expenseassistant.zalo.ZaloLinkRepository;
import java.time.Instant;
import java.util.UUID;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Talks to the bot like a Zalo user would. */
@TestComponent
public class BotChat {

    private final InboundEventQueue eventQueue;
    private final InboundEventWorker eventWorker;
    private final ZaloLinkRepository linkRepository;
    private final JdbcClient jdbcClient;

    public BotChat(InboundEventQueue eventQueue, InboundEventWorker eventWorker, ZaloLinkRepository linkRepository,
            JdbcClient jdbcClient) {
        this.eventQueue = eventQueue;
        this.eventWorker = eventWorker;
        this.linkRepository = linkRepository;
        this.jdbcClient = jdbcClient;
    }

    /** Links a new Zalo account and returns its id. */
    public String link(Long userId) {
        String zaloUserId = newZaloUser();
        linkRepository.saveAndFlush(new ZaloLink(zaloUserId, userId));
        return zaloUserId;
    }

    public static String newZaloUser() {
        return "zalo-" + UUID.randomUUID();
    }

    /** Sends one message and returns the reply. */
    public String say(String zaloUserId, String text) {
        eventQueue.add(new IncomingMessage(
                UUID.randomUUID().toString(), zaloUserId, zaloUserId, text, Instant.now()));
        while (eventWorker.processNext()) {
            // Continue until no event is ready
        }
        return jdbcClient.sql("SELECT text FROM outbound_messages WHERE chat_id = :id ORDER BY id DESC LIMIT 1")
                .param("id", zaloUserId).query(String.class).single();
    }
}
