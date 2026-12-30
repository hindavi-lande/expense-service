package com.example.expense.exception;

import com.example.expense.entity.ExpenseStatus;

public class InvalidStateTransitionException extends RuntimeException {

    public InvalidStateTransitionException(String action, ExpenseStatus currentStatus) {
        super("Cannot " + action + " an expense report in status " + currentStatus);
    }

    public InvalidStateTransitionException(String message) {
        super(message);
    }
}
