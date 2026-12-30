package com.example.expense.entity;

import java.math.BigDecimal;

public enum ExpenseCategory {
    TRAVEL(new BigDecimal("1000.00")),
    LODGING(new BigDecimal("500.00")),
    MEALS(new BigDecimal("100.00")),
    TRANSPORT(new BigDecimal("300.00")),
    SUPPLIES(new BigDecimal("200.00")),
    OTHER(new BigDecimal("150.00"));

    private final BigDecimal perItemLimit;

    ExpenseCategory(BigDecimal perItemLimit) {
        this.perItemLimit = perItemLimit;
    }

    public BigDecimal getPerItemLimit() {
        return perItemLimit;
    }
}
