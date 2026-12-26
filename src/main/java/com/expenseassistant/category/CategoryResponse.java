package com.expenseassistant.category;

public record CategoryResponse(Long id, String name, EntryType type, boolean fallback) {

    static CategoryResponse from(Category category) {
        return new CategoryResponse(
                category.getId(), category.getName(), category.getType(), category.isFallback());
    }
}
