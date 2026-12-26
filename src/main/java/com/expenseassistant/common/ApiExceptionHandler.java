package com.expenseassistant.common;

import com.expenseassistant.account.AccountLockedException;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Turns every error into a problem detail with a stable {@code code}. */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    public record FieldProblem(String field, String message) {
    }

    @ExceptionHandler
    ProblemDetail handle(ApiException exception) {
        ProblemDetail problem = problem(exception.getStatus(), exception.getCode(), exception.getMessage());
        if (exception instanceof AccountLockedException locked) {
            problem.setProperty("retryAfterSeconds", locked.getRetryAfter().toSeconds());
        }
        return problem;
    }

    /** Two requests changed the same row at the same moment. */
    @ExceptionHandler
    ProblemDetail handle(ObjectOptimisticLockingFailureException exception) {
        return problem(HttpStatus.CONFLICT, "VERSION_CONFLICT", "Changed since it was loaded");
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException exception,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldProblem> errors = exception.getFieldErrors().stream()
                .map(error -> new FieldProblem(error.getField(), error.getDefaultMessage()))
                .toList();
        ProblemDetail problem = exception.getBody();
        problem.setProperty("errors", errors);
        return handleExceptionInternal(exception, problem, headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> createResponseEntity(
            Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        if (body instanceof ProblemDetail problem) {
            problem.setProperty("code", switch (status.value()) {
                case 400 -> "VALIDATION";
                case 404 -> "NOT_FOUND";
                default -> "REQUEST_NOT_SUPPORTED";
            });
        }
        return super.createResponseEntity(body, headers, status, request);
    }

    public static ProblemDetail problem(HttpStatus status, String code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setProperty("code", code);
        return problem;
    }
}
