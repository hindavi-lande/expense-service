package com.example.expense.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "expense_approval_stages")
public class ExpenseApprovalStage {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "report_id", nullable = false)
    private ExpenseReport report;

    @Column(nullable = false)
    private int stageOrder;

    private UUID assignedApproverId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ApprovalStageStatus status;

    private UUID actedBy;

    private UUID onBehalfOf;

    private Instant actedAt;

    @Column(length = 500)
    private String comment;

    protected ExpenseApprovalStage() {
    }

    public ExpenseApprovalStage(ExpenseReport report, int stageOrder, UUID assignedApproverId) {
        this.report = report;
        this.stageOrder = stageOrder;
        this.assignedApproverId = assignedApproverId;
        this.status = ApprovalStageStatus.PENDING;
    }

    public void recordAction(ApprovalStageStatus status, UUID actedBy, UUID onBehalfOf,
                             Instant actedAt, String comment) {
        this.status = status;
        this.actedBy = actedBy;
        this.onBehalfOf = onBehalfOf;
        this.actedAt = actedAt;
        this.comment = comment;
    }

    public UUID getId() {
        return id;
    }

    public ExpenseReport getReport() {
        return report;
    }

    public int getStageOrder() {
        return stageOrder;
    }

    public UUID getAssignedApproverId() {
        return assignedApproverId;
    }

    public ApprovalStageStatus getStatus() {
        return status;
    }

    public UUID getActedBy() {
        return actedBy;
    }

    public UUID getOnBehalfOf() {
        return onBehalfOf;
    }

    public Instant getActedAt() {
        return actedAt;
    }

    public String getComment() {
        return comment;
    }
}
