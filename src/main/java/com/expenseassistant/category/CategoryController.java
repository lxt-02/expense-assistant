package com.expenseassistant.category;

import com.expenseassistant.user.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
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
@RequestMapping("/api/categories")
public class CategoryController {

    public record CreateRequest(@NotBlank @Size(max = 50) String name, @NotNull EntryType type) {
    }

    public record RenameRequest(@NotBlank @Size(max = 50) String name) {
    }

    private final CategoryRepository categoryRepository;
    private final CategoryService categoryService;
    private final CurrentUser currentUser;

    public CategoryController(
            CategoryRepository categoryRepository, CategoryService categoryService, CurrentUser currentUser) {
        this.categoryRepository = categoryRepository;
        this.categoryService = categoryService;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<CategoryResponse> list() {
        return categoryRepository.findByUserIdOrderById(currentUser.id()).stream()
                .map(CategoryResponse::from)
                .toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CategoryResponse create(@Valid @RequestBody CreateRequest request) {
        return CategoryResponse.from(categoryService.create(currentUser.id(), request.name(), request.type()));
    }

    @PutMapping("/{id}")
    public CategoryResponse rename(@PathVariable Long id, @Valid @RequestBody RenameRequest request) {
        return CategoryResponse.from(categoryService.rename(currentUser.id(), id, request.name()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id, @RequestParam(required = false) Long replacementId) {
        categoryService.delete(currentUser.id(), id, replacementId);
    }
}
