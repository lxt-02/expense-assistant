package com.expenseassistant.budget;

import com.expenseassistant.user.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/budgets")
public class BudgetController {

    /** Without a category the budget covers all expenses. */
    public record BudgetRequest(Long categoryId, @NotNull Long amount) {
    }

    public record BudgetResponse(
            long id, Long categoryId, String categoryName, long amount, long spent, long remaining, long percent) {

        static BudgetResponse from(Budget budget) {
            return new BudgetResponse(budget.id(), budget.categoryId(), budget.categoryName(), budget.amount(),
                    budget.spent(), budget.remaining(), budget.percent());
        }
    }

    private final BudgetService budgetService;
    private final CurrentUser currentUser;

    public BudgetController(BudgetService budgetService, CurrentUser currentUser) {
        this.budgetService = budgetService;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<BudgetResponse> list() {
        return budgetService.list(currentUser.id()).stream().map(BudgetResponse::from).toList();
    }

    @PutMapping
    public BudgetResponse save(@Valid @RequestBody BudgetRequest request) {
        return BudgetResponse.from(budgetService.save(currentUser.id(), request.categoryId(), request.amount()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        budgetService.delete(currentUser.id(), id);
    }
}
