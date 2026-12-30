package com.example.expense.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CreateDepartmentBudgetRequest(
        @NotBlank @Size(max = 100) String department,
        @NotNull LocalDate periodStart,
        @NotNull LocalDate periodEnd,
        @NotNull @DecimalMin(value = "0.01") @Digits(integer = 12, fraction = 2) BigDecimal budgetAmount,
        @DecimalMin(value = "0") @DecimalMax(value = "100") @Digits(integer = 3, fraction = 2)
        BigDecimal warningThresholdPercent
) {
    @AssertTrue(message = "periodStart must be on or before periodEnd")
    public boolean isPeriodValid() {
        return periodStart == null || periodEnd == null || !periodStart.isAfter(periodEnd);
    }
}
