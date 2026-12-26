package com.expenseassistant.conversation;

import com.expenseassistant.parser.ParsedEntry;
import java.time.LocalDate;
import java.util.List;

/** A question the bot asked, with everything needed to continue after the answer. */
record PendingQuestion(
        Kind kind,
        LocalDate messageDate,
        String textBefore,
        String textAfter,
        Long amount,
        Long eventId,
        Integer lineNo,
        List<Entry> entries) {

    /** An entry that is recorded after a yes. */
    record Entry(Long categoryId, long amount, String description, LocalDate date) {
    }

    enum Kind {
        /** "Cà phê là 45.000 đ phải không?" */
        AMOUNT,
        /** Record entries from 10,000,000 đ? */
        LARGE_ENTRY,
        /** Which entry of the last message should get the new amount? */
        EDIT_LINE,
        /** Change an entry to 10,000,000 đ or more? */
        LARGE_EDIT
    }

    /** {@code suggestedAmount} may be null. */
    static PendingQuestion amount(LocalDate messageDate, String textBefore, String textAfter, Long suggestedAmount) {
        return new PendingQuestion(Kind.AMOUNT, messageDate, textBefore, textAfter, suggestedAmount, null, null, null);
    }

    static PendingQuestion largeEntries(List<ParsedEntry> parsed) {
        List<Entry> entries = parsed.stream()
                .map(entry -> new Entry(entry.category().getId(), entry.amount(), entry.description(), entry.date()))
                .toList();
        return new PendingQuestion(Kind.LARGE_ENTRY, null, null, null, null, null, null, entries);
    }

    static PendingQuestion editLine(Long eventId, long amount) {
        return new PendingQuestion(Kind.EDIT_LINE, null, null, null, amount, eventId, null, null);
    }

    static PendingQuestion largeEdit(Long eventId, int lineNo, long amount) {
        return new PendingQuestion(Kind.LARGE_EDIT, null, null, null, amount, eventId, lineNo, null);
    }

    /** The original message with the ambiguous amount replaced by a clear one. */
    String textWithAmount(long clearAmount) {
        return textBefore + clearAmount + "đ" + textAfter;
    }
}
