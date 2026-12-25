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
        long version) {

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
                entry.getVersion());
    }
}
