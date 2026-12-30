package com.example.expense.dto;

import com.example.expense.entity.ExpenseReport;
import com.example.expense.entity.ExpenseStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ExpenseReportResponse(
        UUID id,
        UUID employeeId,
        String title,
        ExpenseStatus status,
        List<ExpenseItemResponse> items,
        BigDecimal totalAmount,
        List<ApprovalStageResponse> approvalStages,
        Instant submittedAt,
        UUID decidedBy,
        Instant decidedAt,
        String decisionComment,
        UUID reimbursedBy,
        Instant reimbursedAt,
        Instant createdAt,
        Instant updatedAt
) {
    public static ExpenseReportResponse from(ExpenseReport report) {
        List<ExpenseItemResponse> items = report.getItems().stream()
                .map(ExpenseItemResponse::from)
                .toList();
        BigDecimal totalAmount = items.stream()
                .map(ExpenseItemResponse::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        List<ApprovalStageResponse> approvalStages = report.getApprovalStages().stream()
                .map(ApprovalStageResponse::from)
                .toList();
        return new ExpenseReportResponse(
                report.getId(),
                report.getEmployeeId(),
                report.getTitle(),
                report.getStatus(),
                items,
                totalAmount,
                approvalStages,
                report.getSubmittedAt(),
                report.getDecidedBy(),
                report.getDecidedAt(),
                report.getDecisionComment(),
                report.getReimbursedBy(),
                report.getReimbursedAt(),
                report.getCreatedAt(),
                report.getUpdatedAt()
        );
    }
}
