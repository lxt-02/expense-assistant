package com.expenseassistant.ledger;

import com.expenseassistant.user.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/entries")
public class LedgerController {

    private final LedgerService ledgerService;
    private final CurrentUser currentUser;

    public LedgerController(LedgerService ledgerService, CurrentUser currentUser) {
        this.ledgerService = ledgerService;
        this.currentUser = currentUser;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EntryResponse create(@Valid @RequestBody CreateEntryRequest request) {
        return EntryResponse.from(ledgerService.create(currentUser.id(), request));
    }

    @GetMapping
    public PagedModel<EntryResponse> list(
            EntryFilter filter,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return new PagedModel<>(
                ledgerService.list(currentUser.id(), filter, page, size).map(EntryResponse::from));
    }

    @GetMapping("/{id}")
    public EntryResponse get(@PathVariable Long id) {
        return EntryResponse.from(ledgerService.get(currentUser.id(), id));
    }

    @PutMapping("/{id}")
    public EntryResponse update(@PathVariable Long id, @Valid @RequestBody UpdateEntryRequest request) {
        return EntryResponse.from(ledgerService.update(currentUser.id(), id, request));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@PathVariable Long id) {
        ledgerService.cancel(currentUser.id(), id);
    }
}
