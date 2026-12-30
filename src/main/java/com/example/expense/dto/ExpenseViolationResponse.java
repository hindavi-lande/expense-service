package com.example.expense.dto;

import com.example.expense.entity.ExpenseCategory;

import java.math.BigDecimal;
import java.util.UUID;

public record ExpenseViolationResponse(
        ExpenseViolationCode code,
        String message,
        UUID itemId,
        ExpenseCategory category,
        String field,
        BigDecimal actualValue,
        BigDecimal limitValue
) {
}
