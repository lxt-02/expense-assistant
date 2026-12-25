package com.expenseassistant.conversation;

import com.expenseassistant.category.CategoryRepository;
import com.expenseassistant.ledger.LedgerEntry;
import com.expenseassistant.ledger.LedgerEntryRepository;
import com.expenseassistant.parser.MessageParser;
import com.expenseassistant.parser.ParseResult.NeedsClarification;
import com.expenseassistant.parser.ParseResult.NotUnderstood;
import com.expenseassistant.parser.ParseResult.Understood;
import com.expenseassistant.parser.ParsedEntry;
import com.expenseassistant.zalo.InboundEvent;
import com.expenseassistant.zalo.ZaloLink;
import com.expenseassistant.zalo.ZaloLinkRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Decides what a message does to the ledger and what the bot answers. */
@Service
public class MessageHandler {

    /** Larger entries are not recorded without a confirmation (BR-06). */
    private static final long CONFIRMATION_AMOUNT = 10_000_000;

    private final ZaloLinkRepository zaloLinkRepository;
    private final CategoryRepository categoryRepository;
    private final LedgerEntryRepository entryRepository;
    private final MessageParser messageParser;
    private final Clock clock;

    public MessageHandler(ZaloLinkRepository zaloLinkRepository, CategoryRepository categoryRepository,
            LedgerEntryRepository entryRepository, MessageParser messageParser, Clock clock) {
        this.zaloLinkRepository = zaloLinkRepository;
        this.categoryRepository = categoryRepository;
        this.entryRepository = entryRepository;
        this.messageParser = messageParser;
        this.clock = clock;
    }

    /** Runs in the transaction that also stores the returned reply. */
    @Transactional(propagation = Propagation.MANDATORY)
    public String handle(InboundEvent event) {
        Optional<ZaloLink> link = zaloLinkRepository.findByZaloUserId(event.zaloUserId());
        if (link.isEmpty()) {
            return ReplyTexts.LINK_FIRST;
        }
        // The day the message was sent, even if it is processed after midnight
        LocalDate sentDate = LocalDate.ofInstant(event.sentAt(), clock.getZone());
        var categories = categoryRepository.findByUserIdOrderById(link.get().getUserId());
        return switch (messageParser.parse(event.content(), sentDate, categories)) {
            case Understood understood -> record(event, understood.entries());
            case NeedsClarification clarification -> ReplyTexts.clarify(clarification);
            case NotUnderstood notUnderstood -> ReplyTexts.NOT_UNDERSTOOD;
        };
    }

    private String record(InboundEvent event, List<ParsedEntry> parsedEntries) {
        for (ParsedEntry parsed : parsedEntries) {
            if (parsed.amount() >= CONFIRMATION_AMOUNT) {
                return ReplyTexts.tooLarge(parsed);
            }
        }
        List<LedgerEntry> entries = new ArrayList<>();
        for (ParsedEntry parsed : parsedEntries) {
            entries.add(LedgerEntry.fromMessage(event.id(), entries.size() + 1,
                    parsed.category(), parsed.amount(), parsed.description(), parsed.date()));
        }
        entryRepository.saveAll(entries);
        return ReplyTexts.recorded(parsedEntries);
    }
}
