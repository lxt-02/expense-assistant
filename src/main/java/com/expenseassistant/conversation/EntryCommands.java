package com.expenseassistant.conversation;

import com.expenseassistant.ledger.EntryStatus;
import com.expenseassistant.ledger.LedgerEntry;
import com.expenseassistant.ledger.LedgerRules;
import com.expenseassistant.ledger.MessageLedger;
import com.expenseassistant.zalo.InboundEvent;
import java.time.Duration;
import java.util.List;
import java.util.function.Function;
import org.springframework.stereotype.Component;

/** The commands "hủy" and "sửa 50k" for the entries of the last message (UC-04). Returns the reply. */
@Component
class EntryCommands {

    private static final Duration CHANGEABLE_FOR = Duration.ofHours(24);

    private final MessageLedger ledger;
    private final PendingQuestionStore questionStore;

    EntryCommands(MessageLedger ledger, PendingQuestionStore questionStore) {
        this.ledger = ledger;
        this.questionStore = questionStore;
    }

    String cancelLast(Long userId, InboundEvent event) {
        return withLastEntries(userId, event, entries -> {
            ledger.cancel(entries);
            return ReplyTexts.cancelled(entries);
        });
    }

    String editLast(Long userId, InboundEvent event, long amount) {
        if (!LedgerRules.isAmountAllowed(amount)) {
            return ReplyTexts.AMOUNT_NOT_ALLOWED;
        }
        return withLastEntries(userId, event, entries -> {
            if (entries.size() == 1) {
                return edit(userId, event, entries.getFirst(), amount);
            }
            questionStore.save(userId,
                    PendingQuestion.editLine(entries.getFirst().getEventId(), amount), event.sentAt());
            return ReplyTexts.askWhichEntry(entries, amount);
        });
    }

    /** Continues after "Bạn muốn sửa khoản số mấy". */
    String editLine(Long userId, InboundEvent event, PendingQuestion question, int lineNo) {
        List<LedgerEntry> entries = activeEntries(ledger.findByMessage(userId, question.eventId()));
        return entries.stream()
                .filter(entry -> entry.getLineNo() == lineNo)
                .findFirst()
                .map(entry -> edit(userId, event, entry, question.amount()))
                .orElseGet(() -> {
                    if (entries.isEmpty()) {
                        return ReplyTexts.ALREADY_CANCELLED;
                    }
                    questionStore.save(userId, question, event.sentAt());
                    return ReplyTexts.askWhichEntry(entries, question.amount());
                });
    }

    /** Continues after the confirmation of a large new amount. */
    String confirmEdit(Long userId, PendingQuestion question) {
        return activeEntries(ledger.findByMessage(userId, question.eventId())).stream()
                .filter(entry -> entry.getLineNo().equals(question.lineNo()))
                .findFirst()
                .map(entry -> changeAmount(entry, question.amount()))
                .orElse(ReplyTexts.ALREADY_CANCELLED);
    }

    private String edit(Long userId, InboundEvent event, LedgerEntry entry, long amount) {
        if (amount >= LedgerRules.CONFIRMATION_AMOUNT && !entry.isChangedOnWeb()) {
            questionStore.save(userId,
                    PendingQuestion.largeEdit(entry.getEventId(), entry.getLineNo(), amount), event.sentAt());
            return ReplyTexts.confirmLargeEdit(entry, amount);
        }
        return changeAmount(entry, amount);
    }

    private String changeAmount(LedgerEntry entry, long amount) {
        if (entry.isChangedOnWeb()) {
            return ReplyTexts.changedOnWeb(List.of(entry));
        }
        ledger.changeAmount(entry, amount);
        return ReplyTexts.amountChanged(entry);
    }

    private String withLastEntries(Long userId, InboundEvent event, Function<List<LedgerEntry>, String> action) {
        List<LedgerEntry> lastRecorded = ledger.findLastRecorded(userId);
        if (lastRecorded.isEmpty()
                || lastRecorded.getFirst().getCreatedAt().isBefore(event.sentAt().minus(CHANGEABLE_FOR))) {
            return ReplyTexts.NOTHING_TO_CHANGE;
        }
        List<LedgerEntry> entries = activeEntries(lastRecorded);
        if (entries.isEmpty()) {
            return ReplyTexts.ALREADY_CANCELLED;
        }
        if (entries.stream().anyMatch(LedgerEntry::isChangedOnWeb)) {
            return ReplyTexts.changedOnWeb(entries);
        }
        return action.apply(entries);
    }

    private static List<LedgerEntry> activeEntries(List<LedgerEntry> entries) {
        return entries.stream().filter(entry -> entry.getStatus() == EntryStatus.ACTIVE).toList();
    }
}
