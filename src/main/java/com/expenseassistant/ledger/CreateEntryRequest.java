package com.expenseassistant.ledger;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record CreateEntryRequest(
        @NotNull Long categoryId,
        @NotNull Long amount,
        @NotBlank @Size(max = LedgerRules.MAX_DESCRIPTION_LENGTH) String description,
        @NotNull LocalDate date) {
}
