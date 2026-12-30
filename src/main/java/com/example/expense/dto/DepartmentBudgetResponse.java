package com.example.expense.dto;

import com.example.expense.entity.BudgetUtilizationStatus;
import com.example.expense.entity.DepartmentBudget;
import com.example.expense.service.DepartmentBudgetGuardrail;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record DepartmentBudgetResponse(
        UUID id,
        String department,
        LocalDate periodStart,
        LocalDate periodEnd,
        BigDecimal budgetAmount,
        BigDecimal warningThresholdPercent,
        BigDecimal spentAmount,
        BigDecimal remainingAmount,
        BigDecimal utilizationPercent,
        BudgetUtilizationStatus utilizationStatus,
        BudgetUtilizationStatus status,
        Instant createdAt,
        Instant updatedAt
) {
    public static DepartmentBudgetResponse from(DepartmentBudget budget,
                                                DepartmentBudgetGuardrail.BudgetUtilization utilization) {
        return new DepartmentBudgetResponse(
                budget.getId(),
                budget.getDepartment(),
                budget.getPeriodStart(),
                budget.getPeriodEnd(),
                budget.getBudgetAmount(),
                budget.getWarningThresholdPercent(),
                utilization.spentAmount(),
                utilization.remainingAmount(),
                utilization.utilizationPercent(),
                utilization.status(),
                utilization.status(),
                budget.getCreatedAt(),
                budget.getUpdatedAt()
        );
    }
}
