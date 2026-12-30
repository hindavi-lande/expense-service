package com.example.expense.dto;

import com.example.expense.entity.ApprovalStageStatus;
import com.example.expense.entity.ExpenseApprovalStage;

import java.time.Instant;
import java.util.UUID;

public record ApprovalStageResponse(
        UUID id,
        int stageOrder,
        UUID assignedApproverId,
        ApprovalStageStatus status,
        UUID actedBy,
        UUID onBehalfOf,
        Instant actedAt,
        String comment
) {
    public static ApprovalStageResponse from(ExpenseApprovalStage stage) {
        return new ApprovalStageResponse(
                stage.getId(),
                stage.getStageOrder(),
                stage.getAssignedApproverId(),
                stage.getStatus(),
                stage.getActedBy(),
                stage.getOnBehalfOf(),
                stage.getActedAt(),
                stage.getComment()
        );
    }
}
