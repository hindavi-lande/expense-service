package com.example.expense.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Entity
@Table(name = "expense_reports")
public class ExpenseReport {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Version
    private Long version;

    @Column(nullable = false, updatable = false)
    private UUID employeeId;

    @Column(nullable = false, length = 200)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ExpenseStatus status;

    @OneToMany(mappedBy = "report", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ExpenseItem> items = new ArrayList<>();

    @OneToMany(mappedBy = "report", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("occurredAt ASC")
    private List<ReportHistory> history = new ArrayList<>();

    @OneToMany(mappedBy = "report", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("stageOrder ASC")
    private List<ExpenseApprovalStage> approvalStages = new ArrayList<>();

    private Instant submittedAt;

    private UUID decidedBy;

    private Instant decidedAt;

    @Column(length = 500)
    private String decisionComment;

    private UUID reimbursedBy;

    private Instant reimbursedAt;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    protected ExpenseReport() {
    }

    public ExpenseReport(UUID employeeId, String title) {
        this.employeeId = employeeId;
        this.title = title;
        this.status = ExpenseStatus.DRAFT;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public void addItem(ExpenseItem item) {
        items.add(item);
        item.setReport(this);
    }

    public void removeItem(ExpenseItem item) {
        items.remove(item);
        item.setReport(null);
    }

    public void addHistory(HistoryAction action, ExpenseStatus fromStatus, ExpenseStatus toStatus,
                           UUID actorId, String comment) {
        addHistory(action, fromStatus, toStatus, actorId, comment, null, null);
    }

    public void addHistory(HistoryAction action, ExpenseStatus fromStatus, ExpenseStatus toStatus,
                           UUID actorId, String comment, Integer stageOrder, UUID onBehalfOf) {
        history.add(new ReportHistory(this, action, fromStatus, toStatus, actorId, comment, stageOrder, onBehalfOf));
    }

    public ExpenseApprovalStage addApprovalStage(int stageOrder, UUID assignedApproverId) {
        ExpenseApprovalStage stage = new ExpenseApprovalStage(this, stageOrder, assignedApproverId);
        approvalStages.add(stage);
        return stage;
    }

    public void clearApprovalStages() {
        approvalStages.clear();
    }

    public Optional<ExpenseApprovalStage> findCurrentPendingStage() {
        return approvalStages.stream()
                .filter(stage -> stage.getStatus() == ApprovalStageStatus.PENDING)
                .min(Comparator.comparingInt(ExpenseApprovalStage::getStageOrder));
    }

    public boolean isEditable() {
        return status == ExpenseStatus.DRAFT || status == ExpenseStatus.REJECTED;
    }

    public UUID getId() {
        return id;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public ExpenseStatus getStatus() {
        return status;
    }

    public void setStatus(ExpenseStatus status) {
        this.status = status;
    }

    public List<ExpenseItem> getItems() {
        return items;
    }

    public List<ReportHistory> getHistory() {
        return history;
    }

    public List<ExpenseApprovalStage> getApprovalStages() {
        return approvalStages;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public void setSubmittedAt(Instant submittedAt) {
        this.submittedAt = submittedAt;
    }

    public UUID getDecidedBy() {
        return decidedBy;
    }

    public void setDecidedBy(UUID decidedBy) {
        this.decidedBy = decidedBy;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public void setDecidedAt(Instant decidedAt) {
        this.decidedAt = decidedAt;
    }

    public String getDecisionComment() {
        return decisionComment;
    }

    public void setDecisionComment(String decisionComment) {
        this.decisionComment = decisionComment;
    }

    public UUID getReimbursedBy() {
        return reimbursedBy;
    }

    public void setReimbursedBy(UUID reimbursedBy) {
        this.reimbursedBy = reimbursedBy;
    }

    public Instant getReimbursedAt() {
        return reimbursedAt;
    }

    public void setReimbursedAt(Instant reimbursedAt) {
        this.reimbursedAt = reimbursedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
