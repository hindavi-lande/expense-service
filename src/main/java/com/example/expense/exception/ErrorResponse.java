package com.example.expense.exception;

import com.example.expense.dto.ExpenseViolationResponse;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public record ErrorResponse(
        int status,
        String error,
        String message,
        Map<String, String> fieldErrors,
        List<ExpenseViolationResponse> violations,
        Instant timestamp
) {
    public ErrorResponse {
        fieldErrors = fieldErrors == null ? Map.of() : fieldErrors;
        violations = violations == null ? List.of() : List.copyOf(violations);
    }

    public static ErrorResponse of(int status, String error, String message) {
        return new ErrorResponse(status, error, message, Map.of(), List.of(), Instant.now());
    }

    public static ErrorResponse of(int status, String error, String message, Map<String, String> fieldErrors) {
        return new ErrorResponse(status, error, message, fieldErrors, List.of(), Instant.now());
    }

    public static ErrorResponse ofViolations(int status, String error, String message,
                                             List<ExpenseViolationResponse> violations) {
        return new ErrorResponse(status, error, message, Map.of(), violations, Instant.now());
    }
}
