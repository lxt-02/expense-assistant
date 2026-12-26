package com.expenseassistant.category;

import com.expenseassistant.common.ApiException;
import java.util.List;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Categories of one user (UC-08). */
@Service
@Transactional
public class CategoryService {

    private static final int MAX_KEYWORD_LENGTH = 50;

    private final CategoryRepository categoryRepository;
    private final JdbcClient jdbcClient;

    public CategoryService(CategoryRepository categoryRepository, JdbcClient jdbcClient) {
        this.categoryRepository = categoryRepository;
        this.jdbcClient = jdbcClient;
    }

    public Category create(Long userId, String name, EntryType type) {
        return save(new Category(userId, name.strip(), type, List.of(), false));
    }

    public Category rename(Long userId, Long categoryId, String name) {
        Category category = find(userId, categoryId);
        category.rename(name.strip());
        return save(category);
    }

    /** Moves everything to the replacement, which is required while the category is in use. */
    public void delete(Long userId, Long categoryId, Long replacementId) {
        Category category = find(userId, categoryId);
        if (category.isFallback()) {
            throw ApiException.conflict("CATEGORY_FALLBACK", "This category is needed for unknown words");
        }
        if (replacementId == null && isInUse(categoryId)) {
            throw ApiException.conflict("CATEGORY_IN_USE", "Choose a replacement category");
        }
        Category replacement = replacementId == null
                ? fallback(userId, category.getType())
                : find(userId, replacementId);
        if (replacement.getId().equals(categoryId) || replacement.getType() != category.getType()) {
            throw ApiException.badRequest("INVALID_ENTRY", "The replacement must be another category of the same type");
        }
        // Cancelled entries move too, and the new version tells open web pages to reload
        jdbcClient.sql("""
                        UPDATE ledger_entries SET category_id = :replacementId, version = version + 1
                        WHERE category_id = :categoryId
                        """)
                .param("replacementId", replacement.getId())
                .param("categoryId", categoryId)
                .update();
        jdbcClient.sql("DELETE FROM budgets WHERE category_id = :categoryId")
                .param("categoryId", categoryId)
                .update();
        replacement.addKeywords(category.getKeywords());
        categoryRepository.delete(category);
    }

    /** Remembers the words of an entry for the category the user chose on the web. */
    public void learnKeyword(Long userId, String description, Category chosen) {
        String keyword = description.strip().toLowerCase(Locale.ROOT);
        if (keyword.length() > MAX_KEYWORD_LENGTH) {
            return;
        }
        categoryRepository.findByUserIdOrderById(userId).forEach(category -> category.removeKeyword(keyword));
        chosen.addKeywords(List.of(keyword));
    }

    private boolean isInUse(Long categoryId) {
        return jdbcClient.sql("""
                        SELECT EXISTS (SELECT 1 FROM ledger_entries
                                       WHERE category_id = :categoryId AND status = 'ACTIVE')
                            OR EXISTS (SELECT 1 FROM budgets WHERE category_id = :categoryId)
                        """)
                .param("categoryId", categoryId)
                .query(Boolean.class)
                .single();
    }

    private Category fallback(Long userId, EntryType type) {
        return categoryRepository.findByUserIdOrderById(userId).stream()
                .filter(category -> category.isFallback() && category.getType() == type)
                .findFirst()
                .orElseThrow();
    }

    private Category find(Long userId, Long categoryId) {
        return categoryRepository.findByIdAndUserId(categoryId, userId).orElseThrow(ApiException::notFound);
    }

    private Category save(Category category) {
        try {
            return categoryRepository.saveAndFlush(category);
        } catch (DataIntegrityViolationException exception) {
            throw ApiException.conflict("CATEGORY_NAME_EXISTS", "There is already a category with this name");
        }
    }
}
