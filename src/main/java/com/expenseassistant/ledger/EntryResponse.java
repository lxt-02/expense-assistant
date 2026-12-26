package com.expenseassistant.ledger;

import com.expenseassistant.category.EntryType;
import java.time.LocalDate;

public record EntryResponse(
        Long id,
        EntryType type,
        long amount,
        String description,
        LocalDate date,
        Long categoryId,
        String categoryName,
        EntryStatus status,
        Source source,
        long version) {

    public enum Source {
        WEB,
        ZALO
    }

    static EntryResponse from(LedgerEntry entry) {
        return new EntryResponse(
                entry.getId(),
                entry.getType(),
                entry.getAmount(),
                entry.getDescription(),
                entry.getEntryDate(),
                entry.getCategory().getId(),
                entry.getCategory().getName(),
                entry.getStatus(),
                entry.getEventId() == null ? Source.WEB : Source.ZALO,
                entry.getVersion());
    }
}
