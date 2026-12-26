package com.expenseassistant.category;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "categories")
public class Category {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private Long userId;

    @Column(nullable = false, length = 50)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private EntryType type;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false, columnDefinition = "text[]")
    private List<String> keywords;

    @Column(nullable = false)
    private boolean fallback;

    protected Category() {
        // Required by JPA
    }

    public Category(Long userId, String name, EntryType type, List<String> keywords, boolean fallback) {
        this.userId = userId;
        this.name = name;
        this.type = type;
        this.keywords = List.copyOf(keywords);
        this.fallback = fallback;
    }

    void rename(String name) {
        this.name = name;
    }

    void addKeywords(Collection<String> added) {
        Set<String> all = new LinkedHashSet<>(keywords);
        all.addAll(added);
        this.keywords = List.copyOf(all);
    }

    void removeKeyword(String keyword) {
        this.keywords = keywords.stream().filter(existing -> !existing.equals(keyword)).toList();
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public String getName() {
        return name;
    }

    public EntryType getType() {
        return type;
    }

    public List<String> getKeywords() {
        return keywords;
    }

    public boolean isFallback() {
        return fallback;
    }
}
