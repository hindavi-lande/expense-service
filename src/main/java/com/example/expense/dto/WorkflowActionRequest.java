package com.example.expense.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record WorkflowActionRequest(
        @NotNull UUID actorId,
        @Size(max = 500) String comment
) {
}
