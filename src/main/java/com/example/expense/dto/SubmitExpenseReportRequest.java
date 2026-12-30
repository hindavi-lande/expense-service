package com.example.expense.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record SubmitExpenseReportRequest(
        @NotNull UUID actorId,
        @Size(max = 500) String comment,
        List<@NotNull UUID> approverIds
) {
}
