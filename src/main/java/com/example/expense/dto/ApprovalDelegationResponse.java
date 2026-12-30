package com.example.expense.dto;

import com.example.expense.entity.ApprovalDelegation;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record ApprovalDelegationResponse(
        UUID id,
        UUID delegatorId,
        UUID delegateId,
        LocalDate effectiveFrom,
        LocalDate effectiveTo,
        Instant createdAt,
        Instant updatedAt,
        Instant deletedAt
) {
    public static ApprovalDelegationResponse from(ApprovalDelegation delegation) {
        return new ApprovalDelegationResponse(
                delegation.getId(),
                delegation.getDelegatorId(),
                delegation.getDelegateId(),
                delegation.getEffectiveFrom(),
                delegation.getEffectiveTo(),
                delegation.getCreatedAt(),
                delegation.getUpdatedAt(),
                delegation.getDeletedAt()
        );
    }
}
