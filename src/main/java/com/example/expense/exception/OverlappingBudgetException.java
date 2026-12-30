package com.example.expense.exception;

public class OverlappingBudgetException extends RuntimeException {

    public OverlappingBudgetException(String message) {
        super(message);
    }
}
