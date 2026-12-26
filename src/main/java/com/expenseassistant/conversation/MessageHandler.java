package com.expenseassistant.conversation;

import com.expenseassistant.ai.AiMessageReader;
import com.expenseassistant.budget.Budget;
import com.expenseassistant.budget.BudgetService;
import com.expenseassistant.category.Category;
import com.expenseassistant.category.CategoryRepository;
import com.expenseassistant.ledger.LedgerEntry;
import com.expenseassistant.ledger.LedgerRules;
import com.expenseassistant.ledger.MessageLedger;
import com.expenseassistant.link.ZaloLinkService;
import com.expenseassistant.parser.ParseResult;
import com.expenseassistant.parser.ParseResult.NeedsClarification;
import com.expenseassistant.parser.ParseResult.NotUnderstood;
import com.expenseassistant.parser.ParseResult.Reason;
import com.expenseassistant.parser.ParseResult.Understood;
import com.expenseassistant.parser.ParsedEntry;
import com.expenseassistant.parser.Reading;
import com.expenseassistant.parser.RuleReader;
import com.expenseassistant.parser.ShortMessageReader;
import com.expenseassistant.user.User;
import com.expenseassistant.user.UserRepository;
import com.expenseassistant.zalo.InboundEvent;
import com.expenseassistant.zalo.InboundEventQueue;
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
    private final ZaloLinkService linkService;
    private final InboundEventQueue eventQueue;
    private final CategoryRepository categoryRepository;
    private final UserRepository userRepository;
    private final RuleReader ruleReader;
    private final AiMessageReader aiReader;
    private final QuestionAnswers questionAnswers;
    private final MessageLedger ledger;
    private final EntryCommands entryCommands;
    private final PendingQuestionStore questionStore;
    private final BudgetService budgetService;
    private final Clock clock;

    public MessageHandler(ZaloLinkRepository zaloLinkRepository, ZaloLinkService linkService,
            InboundEventQueue eventQueue, CategoryRepository categoryRepository,
            UserRepository userRepository, RuleReader ruleReader, AiMessageReader aiReader,
            QuestionAnswers questionAnswers,
            MessageLedger ledger, EntryCommands entryCommands,
            PendingQuestionStore questionStore, BudgetService budgetService, Clock clock) {
        this.zaloLinkRepository = zaloLinkRepository;
        this.linkService = linkService;
        this.eventQueue = eventQueue;
        this.categoryRepository = categoryRepository;
        this.userRepository = userRepository;
        this.ruleReader = ruleReader;
        this.aiReader = aiReader;
        this.questionAnswers = questionAnswers;
        this.ledger = ledger;
        this.entryCommands = entryCommands;
        this.questionStore = questionStore;
        this.budgetService = budgetService;
        this.clock = clock;
    }

    /**
     * Runs in the transaction that also stores the returned reply.
     *
     * @param aiReading null at first; after an {@link AiNeededException} the answer of the AI
     */
    @Transactional(propagation = Propagation.MANDATORY)
    String handle(InboundEvent event, Reading aiReading) {
        Optional<ZaloLink> link = zaloLinkRepository.findByZaloUserId(event.zaloUserId());
        if (link.isEmpty()) {
            return linkOrExplain(event);
        }
        Long userId = link.get().getUserId();
        eventQueue.assignUser(event, userId);
        if (linkService.isOpenCode(event.content())) {
            return ReplyTexts.ALREADY_LINKED;
        }
        ShortMessageReader message = ShortMessageReader.of(event.content());

        // A message that does not answer the open question drops it (BR-05)
        List<Budget> budgetsBefore = budgetService.list(userId);
        Optional<String> answered = questionStore.take(userId, event.sentAt())
                .flatMap(question -> answer(userId, event, question, message));
        String reply = answered.orElseGet(() -> handleNew(userId, event, message, aiReading));
        return ReplyTexts.withAlerts(reply, budgetAlerts(userId, budgetsBefore));
    }

    private List<BudgetService.Alert> budgetAlerts(Long userId, List<Budget> before) {
        if (before.isEmpty()) {
            return List.of();
        }
        ledger.flush();
        return budgetService.newAlerts(before, budgetService.list(userId));
    }

    private String linkOrExplain(InboundEvent event) {
        if (!linkService.looksLikeCode(event.content())) {
            return ReplyTexts.LINK_FIRST;
        }
        return switch (linkService.link(event.zaloUserId(), event.content())) {
            case LINKED -> {
                zaloLinkRepository.findByZaloUserId(event.zaloUserId())
                        .ifPresent(link -> eventQueue.assignUser(event, link.getUserId()));
                yield ReplyTexts.LINKED;
            }
            case WRONG_CODE -> ReplyTexts.WRONG_CODE;
            case BLOCKED -> ReplyTexts.TOO_MANY_CODES;
            case TRIAL_FULL -> ReplyTexts.TRIAL_FULL;
        };
    }

    private boolean mayUseAi(Long userId) {
        return aiReader.isEnabled() && userRepository.findById(userId).map(User::isAiConsent).orElse(false);
    }

    private String handleNew(Long userId, InboundEvent event, ShortMessageReader message, Reading aiReading) {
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
        if (aiReading != null) {
            return replyTo(userId, event, aiReading, sentDate);
        }
        List<Category> categories = categoryRepository.findByUserIdOrderById(userId);
        Reading reading = ruleReader.read(event.content(), sentDate, categories);
        if (reading.isIncomplete() && mayUseAi(userId)) {
            throw new AiNeededException(userId, sentDate, categories);
        }
        return replyTo(userId, event, reading, sentDate);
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
                yield amount.map(value -> readAndRecord(
                        userId, event, question.textWithAmount(value), question.messageDate()));
            }
            case LARGE_ENTRY -> {
                if (message.isYes()) {
                    yield Optional.of(recordConfirmed(userId, event, question.entries()));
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

    /** Reads the text with the rules and records what it says. */
    private String readAndRecord(Long userId, InboundEvent event, String text, LocalDate messageDate) {
        Reading reading = ruleReader.read(text, messageDate, categoryRepository.findByUserIdOrderById(userId));
        return replyTo(userId, event, reading, messageDate);
    }

    private String replyTo(Long userId, InboundEvent event, Reading reading, LocalDate messageDate) {
        return switch (reading) {
            case Reading.Entries entries -> recordOrAsk(userId, event, entries.result(), messageDate);
            case Reading.Question asked -> questionAnswers.answer(userId, asked.question());
            case Reading.UnsupportedQuestion unsupported -> QuestionTexts.SUPPORTED_QUESTIONS;
            case Reading.Unclear unclear -> unclear.question();
            case Reading.Unrelated unrelated -> ReplyTexts.UNRELATED;
            case Reading.NotUnderstood notUnderstood -> ReplyTexts.NOT_UNDERSTOOD;
        };
    }

    private String recordOrAsk(Long userId, InboundEvent event, ParseResult result, LocalDate messageDate) {
        return switch (result) {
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
                if (!largeEntries.isEmpty()) {
                    questionStore.save(userId, PendingQuestion.largeEntries(understood.entries()), event.sentAt());
                    yield ReplyTexts.confirmLargeEntries(largeEntries);
                }
                yield record(event, understood.entries());
            }
        };
    }

    private String recordConfirmed(Long userId, InboundEvent event, List<PendingQuestion.Entry> confirmed) {
        List<ParsedEntry> entries = new ArrayList<>();
        for (PendingQuestion.Entry entry : confirmed) {
            Optional<Category> category = categoryRepository.findByIdAndUserId(entry.categoryId(), userId);
            if (category.isEmpty()) {
                // Deleted on the web in the meantime
                return ReplyTexts.NOTHING_RECORDED;
            }
            entries.add(new ParsedEntry(category.get(), entry.amount(), entry.description(), entry.date()));
        }
        return record(event, entries);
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
