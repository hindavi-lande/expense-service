package com.example.expense.service;

import com.example.expense.entity.ExpenseCategory;
import com.example.expense.exception.BusinessRuleViolationException;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

@Component
public class ExpensePolicy {

    public void validateItem(ExpenseCategory category, BigDecimal amount) {
        BigDecimal limit = category.getPerItemLimit();
        if (amount.compareTo(limit) > 0) {
            throw new BusinessRuleViolationException(
                    "Item amount " + amount + " exceeds the policy limit of " + limit + " for " + category);
        }
    }
}
