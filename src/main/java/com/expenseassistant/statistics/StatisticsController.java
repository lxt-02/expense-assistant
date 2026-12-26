package com.expenseassistant.statistics;

import com.expenseassistant.statistics.Statistics.CategoryTotal;
import com.expenseassistant.statistics.Statistics.DayTotal;
import com.expenseassistant.statistics.Statistics.Filter;
import com.expenseassistant.statistics.Statistics.MonthTotal;
import com.expenseassistant.statistics.Statistics.Summary;
import com.expenseassistant.user.CurrentUser;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Clock;
import java.time.YearMonth;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Numbers for the charts (UC-09). */
@RestController
@RequestMapping("/api/stats")
public class StatisticsController {

    /** {@code percent} has one decimal place. */
    public record CategoryShare(long categoryId, String categoryName, long amount, double percent) {
    }

    private final Statistics statistics;
    private final CurrentUser currentUser;
    private final Clock clock;

    public StatisticsController(Statistics statistics, CurrentUser currentUser, Clock clock) {
        this.statistics = statistics;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @GetMapping("/summary")
    public Summary summary(Filter filter) {
        return statistics.summary(currentUser.id(), filter);
    }

    @GetMapping("/daily")
    public List<DayTotal> daily(@RequestParam YearMonth month) {
        return statistics.daily(currentUser.id(), month);
    }

    @GetMapping("/categories")
    public List<CategoryShare> categories(@RequestParam YearMonth month) {
        List<CategoryTotal> totals =
                statistics.expensesByCategory(currentUser.id(), month.atDay(1), month.atEndOfMonth());
        long sum = totals.stream().mapToLong(CategoryTotal::amount).sum();
        return totals.stream()
                .map(total -> new CategoryShare(total.categoryId(), total.categoryName(), total.amount(),
                        Math.round(total.amount() * 1000.0 / sum) / 10.0))
                .toList();
    }

    @GetMapping("/monthly")
    public List<MonthTotal> monthly(@RequestParam(defaultValue = "6") @Min(1) @Max(24) int months) {
        return statistics.monthly(currentUser.id(), YearMonth.now(clock), months);
    }
}
