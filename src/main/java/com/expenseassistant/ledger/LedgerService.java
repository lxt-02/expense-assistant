package com.expenseassistant.ledger;

import com.expenseassistant.category.Category;
import com.expenseassistant.category.CategoryRepository;
import com.expenseassistant.category.CategoryService;
import com.expenseassistant.common.ApiException;
import java.time.Clock;
import java.time.LocalDate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class LedgerService {

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "entryDate", "id");

    private final LedgerEntryRepository entryRepository;
    private final CategoryRepository categoryRepository;
    private final CategoryService categoryService;
    private final Clock clock;

    public LedgerService(LedgerEntryRepository entryRepository, CategoryRepository categoryRepository,
            CategoryService categoryService, Clock clock) {
        this.entryRepository = entryRepository;
        this.categoryRepository = categoryRepository;
        this.categoryService = categoryService;
        this.clock = clock;
    }

    public LedgerEntry create(Long userId, CreateEntryRequest request) {
        checkAmount(request.amount());
        checkDate(request.date());
        Category category = findCategory(userId, request.categoryId());
        return entryRepository.save(
                new LedgerEntry(category, request.amount(), request.description().strip(), request.date()));
    }

    @Transactional(readOnly = true)
    public Page<LedgerEntry> list(Long userId, EntryFilter filter, int page, int size) {
        return entryRepository.findAll(filter.forUser(userId), PageRequest.of(page, size, NEWEST_FIRST));
    }

    @Transactional(readOnly = true)
    public LedgerEntry get(Long userId, Long entryId) {
        return entryRepository.findByIdAndUserId(entryId, userId).orElseThrow(ApiException::notFound);
    }

    public LedgerEntry update(Long userId, Long entryId, UpdateEntryRequest request) {
        LedgerEntry entry = get(userId, entryId);
        if (entry.getStatus() == EntryStatus.CANCELLED) {
            throw ApiException.conflict("ENTRY_CANCELLED", "Entry is already cancelled");
        }
        if (entry.getVersion() != request.version()) {
            throw ApiException.conflict("VERSION_CONFLICT", "Entry was changed since it was loaded");
        }
        checkAmount(request.amount());
        // An entry that has become older than one year can still be edited if its date stays the same
        if (!request.date().equals(entry.getEntryDate())) {
            checkDate(request.date());
        }
        Category category = findCategory(userId, request.categoryId());
        if (entry.getEventId() != null && !category.getId().equals(entry.getCategory().getId())) {
            // The next message with these words goes to the category the user chose
            categoryService.learnKeyword(userId, entry.getDescription(), category);
        }
        entry.changeOnWeb(category, request.amount(), request.description().strip(), request.date());
        // Flush now so the response carries the new version
        return entryRepository.saveAndFlush(entry);
    }

    /** Marks the entry as cancelled (BR-14). Cancelling twice changes nothing. */
    public void cancel(Long userId, Long entryId) {
        get(userId, entryId).cancel();
    }

    private Category findCategory(Long userId, Long categoryId) {
        return categoryRepository.findByIdAndUserId(categoryId, userId)
                .orElseThrow(() -> ApiException.badRequest("INVALID_ENTRY", "Category does not exist"));
    }

    private void checkAmount(long amount) {
        if (!LedgerRules.isAmountAllowed(amount)) {
            throw ApiException.badRequest("INVALID_ENTRY", "Amount must be between %d and %d"
                    .formatted(LedgerRules.MIN_AMOUNT, LedgerRules.MAX_AMOUNT));
        }
    }

    private void checkDate(LocalDate date) {
        if (!LedgerRules.isDateAllowed(date, LocalDate.now(clock))) {
            throw ApiException.badRequest(
                    "INVALID_ENTRY", "Date must not be in the future or more than one year ago");
        }
    }
}
