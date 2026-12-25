package com.expenseassistant.ledger;

import com.expenseassistant.category.Category;
import com.expenseassistant.category.EntryType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "ledger_entries")
public class LedgerEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private Long userId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    /** Always the type of the category. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private EntryType type;

    @Column(nullable = false)
    private long amount;

    @Column(nullable = false, length = LedgerRules.MAX_DESCRIPTION_LENGTH)
    private String description;

    @Column(nullable = false)
    private LocalDate entryDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private EntryStatus status = EntryStatus.ACTIVE;

    /** The Zalo message that created this entry; null for entries created on the web. */
    @Column(updatable = false)
    private Long eventId;

    /** Position of the entry in that message, starting at 1. */
    @Column(updatable = false)
    private Integer lineNo;

    /** The user edited this entry on the web, so the bot leaves it alone. */
    @Column(nullable = false)
    private boolean changedOnWeb;

    @Version
    private long version;

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected LedgerEntry() {
        // Required by JPA
    }

    public LedgerEntry(Category category, long amount, String description, LocalDate entryDate) {
        this.userId = category.getUserId();
        change(category, amount, description, entryDate);
    }

    public static LedgerEntry fromMessage(
            long eventId, int lineNo, Category category, long amount, String description, LocalDate entryDate) {
        LedgerEntry entry = new LedgerEntry(category, amount, description, entryDate);
        entry.eventId = eventId;
        entry.lineNo = lineNo;
        return entry;
    }

    void changeOnWeb(Category category, long amount, String description, LocalDate entryDate) {
        change(category, amount, description, entryDate);
        this.changedOnWeb = true;
    }

    void changeAmount(long amount) {
        this.amount = amount;
    }

    private void change(Category category, long amount, String description, LocalDate entryDate) {
        this.category = category;
        this.type = category.getType();
        this.amount = amount;
        this.description = description;
        this.entryDate = entryDate;
    }

    void cancel() {
        this.status = EntryStatus.CANCELLED;
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public Category getCategory() {
        return category;
    }

    public EntryType getType() {
        return type;
    }

    public long getAmount() {
        return amount;
    }

    public String getDescription() {
        return description;
    }

    public LocalDate getEntryDate() {
        return entryDate;
    }

    public Long getEventId() {
        return eventId;
    }

    public Integer getLineNo() {
        return lineNo;
    }

    public boolean isChangedOnWeb() {
        return changedOnWeb;
    }

    public EntryStatus getStatus() {
        return status;
    }

    public long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
