package com.example.expense.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateExpenseReportRequest(
        @NotBlank @Size(max = 200) String title
) {
}
