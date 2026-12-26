package com.expenseassistant.evaluation;

import com.expenseassistant.evaluation.EvaluationCase.Group;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional
class EvaluationStore {

    record Run(long id, String status, Instant startedAt, Instant finishedAt, String model, String promptVersion,
            int passed, int total) {
    }

    record Result(int caseNo, Group group, String message, String expected, String actual, boolean passed,
            boolean usedAi, long latencyMs, String error) {
    }

    private static final String SELECT_RUNS = """
            SELECT run.id, run.status, run.started_at, run.finished_at, run.model, run.prompt_version,
                   count(*) FILTER (WHERE result.passed) AS passed, count(result.case_no) AS total
            FROM evaluation_runs run
            LEFT JOIN evaluation_results result ON result.run_id = run.id
            """;

    private final JdbcClient jdbcClient;

    EvaluationStore(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /** Empty while another evaluation is running. */
    Optional<Long> start(String model, String promptVersion) {
        // The application of this run was stopped; a case never takes that long
        jdbcClient.sql("""
                        UPDATE evaluation_runs SET status = 'FAILED', finished_at = now()
                        WHERE status = 'RUNNING' AND active_at < now() - INTERVAL '3 minutes'
                        """).update();
        return jdbcClient.sql("""
                        INSERT INTO evaluation_runs (model, prompt_version) VALUES (:model, :version)
                        ON CONFLICT (status) WHERE status = 'RUNNING' DO NOTHING
                        RETURNING id
                        """)
                .param("model", model)
                .param("version", promptVersion)
                .query(Long.class)
                .optional();
    }

    void add(long runId, Result result) {
        jdbcClient.sql("""
                        INSERT INTO evaluation_results (run_id, case_no, group_name, message, expected, actual,
                                                        passed, used_ai, latency_ms, error)
                        VALUES (:runId, :caseNo, :group, :message, :expected, :actual,
                                :passed, :usedAi, :latency, :error)
                        """)
                .param("runId", runId)
                .param("caseNo", result.caseNo())
                .param("group", result.group().name())
                .param("message", result.message())
                .param("expected", result.expected())
                .param("actual", result.actual())
                .param("passed", result.passed())
                .param("usedAi", result.usedAi())
                .param("latency", result.latencyMs())
                .param("error", result.error())
                .update();
        jdbcClient.sql("UPDATE evaluation_runs SET active_at = now() WHERE id = :id").param("id", runId).update();
    }

    void finish(long runId, boolean successful) {
        jdbcClient.sql("UPDATE evaluation_runs SET status = :status, finished_at = now() WHERE id = :id")
                .param("status", successful ? "DONE" : "FAILED")
                .param("id", runId)
                .update();
    }

    @Transactional(readOnly = true)
    List<Run> latestRuns() {
        return jdbcClient.sql(SELECT_RUNS + " GROUP BY run.id ORDER BY run.id DESC LIMIT 50")
                .query(Run.class)
                .list();
    }

    @Transactional(readOnly = true)
    Optional<Run> findRun(long runId) {
        return jdbcClient.sql(SELECT_RUNS + " WHERE run.id = :id GROUP BY run.id")
                .param("id", runId)
                .query(Run.class)
                .optional();
    }

    @Transactional(readOnly = true)
    List<Result> results(long runId) {
        return jdbcClient.sql("""
                        SELECT case_no, group_name AS "group", message, expected, actual, passed, used_ai,
                               latency_ms, error
                        FROM evaluation_results WHERE run_id = :id ORDER BY case_no
                        """)
                .param("id", runId)
                .query(Result.class)
                .list();
    }
}
