package com.expenseassistant.ledger;

import com.expenseassistant.category.EntryType;
import java.time.LocalDate;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.format.annotation.DateTimeFormat;

/** Optional filters of the entry list; a null field does not filter. Both dates are inclusive. */
public record EntryFilter(
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
        Long categoryId,
        EntryType type) {

    /** Active entries of the given user that match the filters. */
    Specification<LedgerEntry> forUser(Long userId) {
        return (entry, query, builder) -> {
            var condition = builder.and(
                    builder.equal(entry.get("userId"), userId),
                    builder.equal(entry.get("status"), EntryStatus.ACTIVE));
            if (from != null) {
                condition = builder.and(condition, builder.greaterThanOrEqualTo(entry.get("entryDate"), from));
            }
            if (to != null) {
                condition = builder.and(condition, builder.lessThanOrEqualTo(entry.get("entryDate"), to));
            }
            if (categoryId != null) {
                condition = builder.and(condition, builder.equal(entry.get("category").get("id"), categoryId));
            }
            if (type != null) {
                condition = builder.and(condition, builder.equal(entry.get("type"), type));
            }
            return condition;
        };
    }
}
