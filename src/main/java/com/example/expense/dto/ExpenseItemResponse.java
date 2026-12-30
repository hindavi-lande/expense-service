package com.example.expense.dto;

import com.example.expense.entity.ExpenseCategory;
import com.example.expense.entity.ExpenseItem;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record ExpenseItemResponse(
        UUID id,
        ExpenseCategory category,
        String description,
        BigDecimal amount,
        LocalDate expenseDate,
        String receiptReference
) {
    public static ExpenseItemResponse from(ExpenseItem item) {
        return new ExpenseItemResponse(
                item.getId(),
                item.getCategory(),
                item.getDescription(),
                item.getAmount(),
                item.getExpenseDate(),
                item.getReceiptReference()
        );
    }
}
