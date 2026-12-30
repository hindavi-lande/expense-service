package com.example.expense.dto;

import com.example.expense.entity.PayoutBatch;
import com.example.expense.entity.PayoutBatchItem;
import com.example.expense.entity.PayoutBatchStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public record PayoutBatchResponse(
        UUID id,
        String reference,
        PayoutBatchStatus status,
        UUID createdBy,
        Instant createdAt,
        Instant updatedAt,
        UUID paidBy,
        Instant paidAt,
        int itemCount,
        BigDecimal totalAmount,
        List<PayoutBatchItemResponse> items
) {
    public static PayoutBatchResponse from(PayoutBatch batch) {
        List<PayoutBatchItemResponse> items = batch.getItems().stream()
                .sorted(Comparator.comparing(PayoutBatchItem::getEmployeeCode)
                        .thenComparing(item -> item.getReport().getId()))
                .map(PayoutBatchItemResponse::from)
                .toList();
        return new PayoutBatchResponse(
                batch.getId(),
                batch.getReference(),
                batch.getStatus(),
                batch.getCreatedBy(),
                batch.getCreatedAt(),
                batch.getUpdatedAt(),
                batch.getPaidBy(),
                batch.getPaidAt(),
                batch.getItemCount(),
                batch.getTotalAmount(),
                items
        );
    }
}
