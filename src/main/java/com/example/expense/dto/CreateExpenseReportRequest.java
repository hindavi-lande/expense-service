package com.example.expense.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CreateExpenseReportRequest(
        @NotNull UUID employeeId,
        @NotBlank @Size(max = 200) String title
) {
}
