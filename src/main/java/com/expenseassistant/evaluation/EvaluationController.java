package com.expenseassistant.evaluation;

import com.expenseassistant.common.ApiException;
import com.expenseassistant.evaluation.EvaluationCase.Group;
import com.expenseassistant.evaluation.EvaluationStore.Result;
import com.expenseassistant.evaluation.EvaluationStore.Run;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/evaluations")
public class EvaluationController {

    public record Started(long id) {
    }

    public record GroupResult(Group group, long passed, long total, int required, boolean ok) {
    }

    public record Details(long id, String status, Instant startedAt, Instant finishedAt, String model,
            String promptVersion, int passed, int total, List<GroupResult> groups, List<Result> results) {
    }

    private final EvaluationService evaluationService;
    private final EvaluationStore store;

    EvaluationController(EvaluationService evaluationService, EvaluationStore store) {
        this.evaluationService = evaluationService;
        this.store = store;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Started start() {
        return new Started(evaluationService.start());
    }

    @GetMapping
    List<Run> list() {
        return store.latestRuns();
    }

    @GetMapping("/{id}")
    public Details get(@PathVariable long id) {
        Run run = store.findRun(id).orElseThrow(ApiException::notFound);
        List<Result> results = store.results(id);
        List<GroupResult> groups = Arrays.stream(Group.values()).map(group -> summarize(group, results)).toList();
        return new Details(run.id(), run.status(), run.startedAt(), run.finishedAt(), run.model(),
                run.promptVersion(), run.passed(), run.total(), groups, results);
    }

    private static GroupResult summarize(Group group, List<Result> results) {
        List<Result> ofGroup = results.stream().filter(result -> result.group() == group).toList();
        long passed = ofGroup.stream().filter(Result::passed).count();
        return new GroupResult(group, passed, ofGroup.size(), group.required(),
                EvaluationService.isGroupOk(group, passed));
    }
}
