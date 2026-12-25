package com.expenseassistant.ledger;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/** {@code version} is the version the client last read; an older one is refused with 409. */
public record UpdateEntryRequest(
        @NotNull Long categoryId,
        @NotNull Long amount,
        @NotBlank @Size(max = LedgerRules.MAX_DESCRIPTION_LENGTH) String description,
        @NotNull LocalDate date,
        @NotNull Long version) {
}
