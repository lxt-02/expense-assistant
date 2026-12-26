package com.expenseassistant.zalo.simulator;

import com.expenseassistant.zalo.InboundEventQueue;
import com.expenseassistant.zalo.IncomingMessage;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Plays the part of Zalo on a developer computer (NFR-11). Exists only in the dev profile. */
@RestController
@Profile("dev")
@ConditionalOnProperty(name = "app.zalo.mode", havingValue = "simulator")
@RequestMapping("/dev/zalo/messages")
public class SimulatorController {

    /** {@code messageId} is optional; send the same one again to simulate a duplicate delivery. */
    public record SendRequest(
            @NotBlank @Size(max = 100) String zaloUserId,
            @NotBlank @Size(max = 2000) String text,
            @Size(max = 100) String messageId) {
    }

    public record SendResponse(String messageId, boolean duplicate) {
    }

    public record Conversation(String text, String status, String reply, String replyStatus) {
    }

    private final InboundEventQueue eventQueue;
    private final JdbcClient jdbcClient;
    private final Clock clock;

    public SimulatorController(InboundEventQueue eventQueue, JdbcClient jdbcClient, Clock clock) {
        this.eventQueue = eventQueue;
        this.jdbcClient = jdbcClient;
        this.clock = clock;
    }

    /** Stores the message like a webhook would. The reply follows within about a second. */
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public SendResponse send(@Valid @RequestBody SendRequest request) {
        String messageId = request.messageId() == null ? UUID.randomUUID().toString() : request.messageId();
        boolean stored = eventQueue.add(new IncomingMessage(
                messageId, request.zaloUserId(), request.zaloUserId(), request.text(), Instant.now(clock)))
                .isPresent();
        return new SendResponse(messageId, !stored);
    }

    /** The latest 20 messages of a simulated user with their replies, newest first. */
    @GetMapping
    public List<Conversation> list(@RequestParam String zaloUserId) {
        return jdbcClient.sql("""
                        SELECT event.content AS text, event.status, message.text AS reply,
                               message.status AS reply_status
                        FROM inbound_events event
                        LEFT JOIN outbound_messages message ON message.event_id = event.id
                        WHERE event.zalo_user_id = :zaloUserId
                        ORDER BY event.id DESC
                        LIMIT 20
                        """)
                .param("zaloUserId", zaloUserId)
                .query(Conversation.class)
                .list();
    }
}
