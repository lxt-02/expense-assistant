package com.expenseassistant.conversation;

import com.expenseassistant.category.CategoryRepository;
import com.expenseassistant.ledger.LedgerEntry;
import com.expenseassistant.ledger.LedgerRules;
import com.expenseassistant.ledger.MessageLedger;
import com.expenseassistant.parser.MessageParser;
import com.expenseassistant.parser.ParseResult.NeedsClarification;
import com.expenseassistant.parser.ParseResult.NotUnderstood;
import com.expenseassistant.parser.ParseResult.Reason;
import com.expenseassistant.parser.ParseResult.Understood;
import com.expenseassistant.parser.ParsedEntry;
import com.expenseassistant.parser.ShortMessageReader;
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

    private final ZaloLinkRepository zaloLinkRepository;
    private final CategoryRepository categoryRepository;
    private final MessageParser messageParser;
    private final MessageLedger ledger;
    private final EntryCommands entryCommands;
    private final PendingQuestionStore questionStore;
    private final Clock clock;

    public MessageHandler(ZaloLinkRepository zaloLinkRepository, CategoryRepository categoryRepository,
            MessageParser messageParser, MessageLedger ledger, EntryCommands entryCommands,
            PendingQuestionStore questionStore, Clock clock) {
        this.zaloLinkRepository = zaloLinkRepository;
        this.categoryRepository = categoryRepository;
        this.messageParser = messageParser;
        this.ledger = ledger;
        this.entryCommands = entryCommands;
        this.questionStore = questionStore;
        this.clock = clock;
    }

    /** Runs in the transaction that also stores the returned reply. */
    @Transactional(propagation = Propagation.MANDATORY)
    public String handle(InboundEvent event) {
        Optional<ZaloLink> link = zaloLinkRepository.findByZaloUserId(event.zaloUserId());
        if (link.isEmpty()) {
            return ReplyTexts.LINK_FIRST;
        }
        Long userId = link.get().getUserId();
        ShortMessageReader message = ShortMessageReader.of(event.content());

        // A message that does not answer the open question drops it (BR-05)
        Optional<String> answered = questionStore.take(userId, event.sentAt())
                .flatMap(question -> answer(userId, event, question, message));
        return answered.orElseGet(() -> handleNew(userId, event, message));
    }

    private String handleNew(Long userId, InboundEvent event, ShortMessageReader message) {
        if (message.isCancel()) {
            return entryCommands.cancelLast(userId, event);
        }
        if (message.isEdit()) {
            return message.editAmount()
                    .map(amount -> entryCommands.editLast(userId, event, amount))
                    .orElse(ReplyTexts.EDIT_HOW);
        }
        if (message.isYes() || message.isNo()) {
            return ReplyTexts.NO_OPEN_QUESTION;
        }
        // The day the message was sent, even if it is processed after midnight
        LocalDate sentDate = LocalDate.ofInstant(event.sentAt(), clock.getZone());
        return recordText(userId, event, event.content(), sentDate, false);
    }

    /** Empty when the message is not an answer to the question. */
    private Optional<String> answer(
            Long userId, InboundEvent event, PendingQuestion question, ShortMessageReader message) {
        boolean refused = message.isNo() || message.isCancel();
        return switch (question.kind()) {
            case AMOUNT -> {
                if (refused) {
                    yield Optional.of(ReplyTexts.NOTHING_RECORDED);
                }
                if (message.isYes() && question.amount() == null) {
                    questionStore.save(userId, question, event.sentAt());
                    yield Optional.of(ReplyTexts.SEND_AMOUNT);
                }
                // "sửa 50k" here corrects the amount in question, not the entry before it
                Optional<Long> amount = message.isYes()
                        ? Optional.of(question.amount())
                        : message.amount().or(message::editAmount);
                yield amount.map(value -> recordText(
                        userId, event, question.textWithAmount(value), question.messageDate(), false));
            }
            case LARGE_ENTRY -> {
                if (message.isYes()) {
                    yield Optional.of(recordText(
                            userId, event, question.textBefore(), question.messageDate(), true));
                }
                yield refused || message.isEdit() ? Optional.of(ReplyTexts.NOTHING_RECORDED) : Optional.empty();
            }
            case EDIT_LINE -> {
                if (refused) {
                    yield Optional.of(ReplyTexts.NOTHING_CHANGED);
                }
                var lineNumber = message.lineNumber();
                yield lineNumber.isPresent()
                        ? Optional.of(entryCommands.editLine(userId, event, question, lineNumber.getAsInt()))
                        : Optional.empty();
            }
            case LARGE_EDIT -> {
                if (message.isYes()) {
                    yield Optional.of(entryCommands.confirmEdit(userId, question));
                }
                yield refused ? Optional.of(ReplyTexts.NOTHING_CHANGED) : Optional.empty();
            }
        };
    }

    private String recordText(
            Long userId, InboundEvent event, String text, LocalDate messageDate, boolean largeEntriesConfirmed) {
        var categories = categoryRepository.findByUserIdOrderById(userId);
        return switch (messageParser.parse(text, messageDate, categories)) {
            case NotUnderstood notUnderstood -> ReplyTexts.NOT_UNDERSTOOD;
            case NeedsClarification clarification -> {
                if (clarification.reason() == Reason.AMBIGUOUS_AMOUNT) {
                    questionStore.save(userId, PendingQuestion.amount(messageDate, clarification.textBefore(),
                            clarification.textAfter(), clarification.suggestedAmount()), event.sentAt());
                }
                yield ReplyTexts.clarify(clarification);
            }
            case Understood understood -> {
                List<ParsedEntry> largeEntries = understood.entries().stream()
                        .filter(entry -> entry.amount() >= LedgerRules.CONFIRMATION_AMOUNT)
                        .toList();
                if (!largeEntries.isEmpty() && !largeEntriesConfirmed) {
                    questionStore.save(userId, PendingQuestion.largeEntry(messageDate, text), event.sentAt());
                    yield ReplyTexts.confirmLargeEntries(largeEntries);
                }
                yield record(event, understood.entries());
            }
        };
    }

    private String record(InboundEvent event, List<ParsedEntry> parsedEntries) {
        List<LedgerEntry> entries = new ArrayList<>();
        for (ParsedEntry parsed : parsedEntries) {
            entries.add(LedgerEntry.fromMessage(event.id(), entries.size() + 1,
                    parsed.category(), parsed.amount(), parsed.description(), parsed.date()));
        }
        ledger.record(entries);
        return ReplyTexts.recorded(entries);
    }
}
