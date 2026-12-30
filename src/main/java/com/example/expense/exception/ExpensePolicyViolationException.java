package com.example.expense.exception;

import com.example.expense.dto.ExpenseViolationResponse;

import java.util.List;
import java.util.stream.Collectors;

public class ExpensePolicyViolationException extends RuntimeException {

    private final List<ExpenseViolationResponse> violations;

    public ExpensePolicyViolationException(String message, List<ExpenseViolationResponse> violations) {
        super(message);
        this.violations = List.copyOf(violations);
    }

    public ExpensePolicyViolationException(List<ExpenseViolationResponse> violations) {
        this(summarize(violations), violations);
    }

    public List<ExpenseViolationResponse> getViolations() {
        return violations;
    }

    private static String summarize(List<ExpenseViolationResponse> violations) {
        if (violations == null || violations.isEmpty()) {
            return "Expense policy violation";
        }
        return violations.stream()
                .map(ExpenseViolationResponse::message)
                .collect(Collectors.joining("; "));
    }
}
