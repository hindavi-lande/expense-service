package com.example.expense.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payout_batch_items")
public class PayoutBatchItem {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "batch_id", nullable = false)
    private PayoutBatch batch;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "report_id", nullable = false, unique = true)
    private ExpenseReport report;

    @Column(nullable = false, updatable = false)
    private UUID employeeId;

    @Column(nullable = false, updatable = false, length = 32)
    private String employeeCode;

    @Column(nullable = false, updatable = false, length = 120)
    private String employeeName;

    @Column(updatable = false, length = 100)
    private String department;

    @Column(nullable = false, updatable = false, length = 200)
    private String reportTitle;

    @Column(nullable = false, updatable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    private Instant reimbursedAt;

    protected PayoutBatchItem() {
    }

    public PayoutBatchItem(ExpenseReport report, Employee employee, BigDecimal amount) {
        this.report = report;
        this.employeeId = employee.getId();
        this.employeeCode = employee.getEmployeeCode();
        this.employeeName = employee.getFullName();
        this.department = employee.getDepartment();
        this.reportTitle = report.getTitle();
        this.amount = amount;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public PayoutBatch getBatch() {
        return batch;
    }

    public void setBatch(PayoutBatch batch) {
        this.batch = batch;
    }

    public ExpenseReport getReport() {
        return report;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public String getEmployeeCode() {
        return employeeCode;
    }

    public String getEmployeeName() {
        return employeeName;
    }

    public String getDepartment() {
        return department;
    }

    public String getReportTitle() {
        return reportTitle;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getReimbursedAt() {
        return reimbursedAt;
    }

    public void setReimbursedAt(Instant reimbursedAt) {
        this.reimbursedAt = reimbursedAt;
    }
}
