package com.example.expense.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.util.UUID;

public record CreateApprovalDelegationRequest(
        @NotNull UUID delegatorId,
        @NotNull UUID delegateId,
        @NotNull LocalDate effectiveFrom,
        @NotNull LocalDate effectiveTo
) {
}
