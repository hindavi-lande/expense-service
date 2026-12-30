package com.example.expense.dto;

import com.example.expense.entity.ExpenseStatus;
import com.example.expense.entity.HistoryAction;
import com.example.expense.entity.ReportHistory;

import java.time.Instant;
import java.util.UUID;

public record ReportHistoryResponse(
        UUID id,
        HistoryAction action,
        ExpenseStatus fromStatus,
        ExpenseStatus toStatus,
        UUID actorId,
        String comment,
        Instant occurredAt
) {
    public static ReportHistoryResponse from(ReportHistory history) {
        return new ReportHistoryResponse(
                history.getId(),
                history.getAction(),
                history.getFromStatus(),
                history.getToStatus(),
                history.getActorId(),
                history.getComment(),
                history.getOccurredAt()
        );
    }
}
