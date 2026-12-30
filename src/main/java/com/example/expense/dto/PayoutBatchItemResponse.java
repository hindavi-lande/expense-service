package com.example.expense.dto;

import com.example.expense.entity.PayoutBatchItem;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PayoutBatchItemResponse(
        UUID id,
        UUID reportId,
        UUID employeeId,
        String employeeCode,
        String employeeName,
        String department,
        String reportTitle,
        BigDecimal amount,
        Instant createdAt,
        Instant reimbursedAt
) {
    public static PayoutBatchItemResponse from(PayoutBatchItem item) {
        return new PayoutBatchItemResponse(
                item.getId(),
                item.getReport().getId(),
                item.getEmployeeId(),
                item.getEmployeeCode(),
                item.getEmployeeName(),
                item.getDepartment(),
                item.getReportTitle(),
                item.getAmount(),
                item.getCreatedAt(),
                item.getReimbursedAt()
        );
    }
}
