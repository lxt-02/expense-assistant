package com.expenseassistant.ledger;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** What the bot may do with the ledger. Runs in the transaction that also stores the reply. */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class MessageLedger {

    private final LedgerEntryRepository entryRepository;

    public MessageLedger(LedgerEntryRepository entryRepository) {
        this.entryRepository = entryRepository;
    }

    public void record(List<LedgerEntry> entries) {
        entryRepository.saveAll(entries);
    }

    /** All entries the user recorded with their latest message, in order; empty if there are none. */
    public List<LedgerEntry> findLastRecorded(Long userId) {
        return entryRepository.findFirstByUserIdAndEventIdIsNotNullOrderByEventIdDesc(userId)
                .map(entry -> findByMessage(userId, entry.getEventId()))
                .orElse(List.of());
    }

    public List<LedgerEntry> findByMessage(Long userId, Long eventId) {
        return entryRepository.findByUserIdAndEventIdOrderByLineNo(userId, eventId);
    }

    public void cancel(List<LedgerEntry> entries) {
        entries.forEach(LedgerEntry::cancel);
    }

    public void changeAmount(LedgerEntry entry, long amount) {
        if (!LedgerRules.isAmountAllowed(amount)) {
            throw new IllegalArgumentException("Amount is not allowed");
        }
        entry.changeAmount(amount);
    }

    /** Writes the changes so far, so that sums include them. */
    public void flush() {
        entryRepository.flush();
    }
}
