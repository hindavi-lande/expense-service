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
@Table(name = "report_history")
public class ReportHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "report_id", nullable = false)
    private ExpenseReport report;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private HistoryAction action;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private ExpenseStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ExpenseStatus toStatus;

    @Column(nullable = false)
    private UUID actorId;

    private Integer stageOrder;

    private UUID onBehalfOf;

    @Column(length = 500)
    private String comment;

    @Column(nullable = false, updatable = false)
    private Instant occurredAt;

    protected ReportHistory() {
    }

    public ReportHistory(ExpenseReport report, HistoryAction action, ExpenseStatus fromStatus,
                         ExpenseStatus toStatus, UUID actorId, String comment) {
        this(report, action, fromStatus, toStatus, actorId, comment, null, null);
    }

    public ReportHistory(ExpenseReport report, HistoryAction action, ExpenseStatus fromStatus,
                         ExpenseStatus toStatus, UUID actorId, String comment,
                         Integer stageOrder, UUID onBehalfOf) {
        this.report = report;
        this.action = action;
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.actorId = actorId;
        this.stageOrder = stageOrder;
        this.onBehalfOf = onBehalfOf;
        this.comment = comment;
        this.occurredAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public ExpenseReport getReport() {
        return report;
    }

    public HistoryAction getAction() {
        return action;
    }

    public ExpenseStatus getFromStatus() {
        return fromStatus;
    }

    public ExpenseStatus getToStatus() {
        return toStatus;
    }

    public UUID getActorId() {
        return actorId;
    }

    public Integer getStageOrder() {
        return stageOrder;
    }

    public UUID getOnBehalfOf() {
        return onBehalfOf;
    }

    public String getComment() {
        return comment;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }
}
