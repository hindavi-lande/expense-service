package com.example.expense.service;

import com.example.expense.dto.CreateExpenseReportRequest;
import com.example.expense.dto.ExpenseItemRequest;
import com.example.expense.dto.ExpenseItemResponse;
import com.example.expense.dto.ExpenseReportResponse;
import com.example.expense.dto.ReportHistoryResponse;
import com.example.expense.dto.UpdateExpenseReportRequest;
import com.example.expense.dto.WorkflowActionRequest;
import com.example.expense.entity.Employee;
import com.example.expense.entity.ExpenseItem;
import com.example.expense.entity.ExpenseReport;
import com.example.expense.entity.ExpenseStatus;
import com.example.expense.entity.HistoryAction;
import com.example.expense.exception.BusinessRuleViolationException;
import com.example.expense.exception.ForbiddenActionException;
import com.example.expense.exception.InvalidStateTransitionException;
import com.example.expense.exception.ResourceNotFoundException;
import com.example.expense.repository.EmployeeRepository;
import com.example.expense.repository.ExpenseItemRepository;
import com.example.expense.repository.ExpenseReportRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class ExpenseReportService {

    private final ExpenseReportRepository expenseReportRepository;
    private final ExpenseItemRepository expenseItemRepository;
    private final EmployeeRepository employeeRepository;
    private final ExpensePolicy expensePolicy;
    private final DepartmentBudgetGuardrail departmentBudgetGuardrail;

    public ExpenseReportService(ExpenseReportRepository expenseReportRepository,
                                ExpenseItemRepository expenseItemRepository,
                                EmployeeRepository employeeRepository,
                                ExpensePolicy expensePolicy,
                                DepartmentBudgetGuardrail departmentBudgetGuardrail) {
        this.expenseReportRepository = expenseReportRepository;
        this.expenseItemRepository = expenseItemRepository;
        this.employeeRepository = employeeRepository;
        this.expensePolicy = expensePolicy;
        this.departmentBudgetGuardrail = departmentBudgetGuardrail;
    }

    @Transactional
    public ExpenseReportResponse create(CreateExpenseReportRequest request) {
        requireEmployee(request.employeeId());
        ExpenseReport report = new ExpenseReport(request.employeeId(), request.title());
        return ExpenseReportResponse.from(expenseReportRepository.saveAndFlush(report));
    }

    @Transactional(readOnly = true)
    public List<ExpenseReportResponse> findAll(UUID employeeId, ExpenseStatus status) {
        List<ExpenseReport> reports;
        if (employeeId != null && status != null) {
            reports = expenseReportRepository.findByEmployeeIdAndStatusOrderByCreatedAtDesc(employeeId, status);
        } else if (employeeId != null) {
            reports = expenseReportRepository.findByEmployeeIdOrderByCreatedAtDesc(employeeId);
        } else if (status != null) {
            reports = expenseReportRepository.findByStatusOrderByCreatedAtDesc(status);
        } else {
            reports = expenseReportRepository.findAllByOrderByCreatedAtDesc();
        }
        return reports.stream()
                .map(ExpenseReportResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public ExpenseReportResponse findById(UUID id) {
        return ExpenseReportResponse.from(getReport(id));
    }

    @Transactional
    public ExpenseReportResponse updateTitle(UUID id, UpdateExpenseReportRequest request) {
        ExpenseReport report = getReport(id);
        requireEditable(report, "update");
        report.setTitle(request.title());
        return ExpenseReportResponse.from(expenseReportRepository.saveAndFlush(report));
    }

    @Transactional
    public void delete(UUID id) {
        ExpenseReport report = getReport(id);
        if (report.getStatus() != ExpenseStatus.DRAFT) {
            throw new InvalidStateTransitionException("delete", report.getStatus());
        }
        expenseReportRepository.delete(report);
    }

    @Transactional
    public ExpenseItemResponse addItem(UUID reportId, ExpenseItemRequest request) {
        ExpenseReport report = getReport(reportId);
        requireEditable(report, "add items to");
        expensePolicy.validateItem(request.category(), request.amount());
        departmentBudgetGuardrail.validateProjectedSpend(
                report.getEmployeeId(), report, request.expenseDate(), request.amount(), null);
        ExpenseItem item = new ExpenseItem(
                request.category(),
                request.description(),
                request.amount(),
                request.expenseDate(),
                request.receiptReference()
        );
        report.addItem(item);
        expenseItemRepository.saveAndFlush(item);
        return ExpenseItemResponse.from(item);
    }

    @Transactional
    public ExpenseItemResponse updateItem(UUID reportId, UUID itemId, ExpenseItemRequest request) {
        ExpenseReport report = getReport(reportId);
        requireEditable(report, "update items on");
        expensePolicy.validateItem(request.category(), request.amount());
        ExpenseItem item = getItem(report, itemId);
        departmentBudgetGuardrail.validateProjectedSpend(
                report.getEmployeeId(), report, request.expenseDate(), request.amount(), itemId);
        item.setCategory(request.category());
        item.setDescription(request.description());
        item.setAmount(request.amount());
        item.setExpenseDate(request.expenseDate());
        item.setReceiptReference(request.receiptReference());
        expenseReportRepository.saveAndFlush(report);
        return ExpenseItemResponse.from(item);
    }

    @Transactional
    public void deleteItem(UUID reportId, UUID itemId) {
        ExpenseReport report = getReport(reportId);
        requireEditable(report, "remove items from");
        ExpenseItem item = getItem(report, itemId);
        report.removeItem(item);
        expenseReportRepository.saveAndFlush(report);
    }

    @Transactional
    public ExpenseReportResponse submit(UUID id, WorkflowActionRequest request) {
        ExpenseReport report = getReport(id);
        requireEditable(report, "submit");
        requireActor(request.actorId());
        if (!report.getEmployeeId().equals(request.actorId())) {
            throw new ForbiddenActionException("Only the report owner can submit it");
        }
        if (report.getItems().isEmpty()) {
            throw new BusinessRuleViolationException(
                    "An expense report must contain at least one item before submission");
        }
        for (ExpenseItem item : report.getItems()) {
            expensePolicy.validateItem(item.getCategory(), item.getAmount());
        }
        for (ExpenseItem item : report.getItems()) {
            departmentBudgetGuardrail.validateProjectedSpend(
                    report.getEmployeeId(), report, item.getExpenseDate(), item.getAmount(), item.getId());
        }
        ExpenseStatus previous = report.getStatus();
        report.setStatus(ExpenseStatus.SUBMITTED);
        report.setSubmittedAt(Instant.now());
        report.setDecidedBy(null);
        report.setDecidedAt(null);
        report.setDecisionComment(null);
        report.setReimbursedBy(null);
        report.setReimbursedAt(null);
        report.addHistory(HistoryAction.SUBMITTED, previous, ExpenseStatus.SUBMITTED, request.actorId(), request.comment());
        return ExpenseReportResponse.from(expenseReportRepository.saveAndFlush(report));
    }

    @Transactional
    public ExpenseReportResponse approve(UUID id, WorkflowActionRequest request) {
        ExpenseReport report = getReport(id);
        if (report.getStatus() != ExpenseStatus.SUBMITTED) {
            throw new InvalidStateTransitionException("approve", report.getStatus());
        }
        requireDistinctActor(report, request.actorId(), "approve");
        ExpenseStatus previous = report.getStatus();
        report.setStatus(ExpenseStatus.APPROVED);
        report.setDecidedBy(request.actorId());
        report.setDecidedAt(Instant.now());
        report.setDecisionComment(normalizeComment(request.comment()));
        report.addHistory(HistoryAction.APPROVED, previous, ExpenseStatus.APPROVED,
                request.actorId(), report.getDecisionComment());
        return ExpenseReportResponse.from(expenseReportRepository.saveAndFlush(report));
    }

    @Transactional
    public ExpenseReportResponse reject(UUID id, WorkflowActionRequest request) {
        ExpenseReport report = getReport(id);
        if (report.getStatus() != ExpenseStatus.SUBMITTED) {
            throw new InvalidStateTransitionException("reject", report.getStatus());
        }
        requireDistinctActor(report, request.actorId(), "reject");
        String comment = normalizeComment(request.comment());
        if (comment == null) {
            throw new BusinessRuleViolationException("A rejection comment is required");
        }
        ExpenseStatus previous = report.getStatus();
        report.setStatus(ExpenseStatus.REJECTED);
        report.setDecidedBy(request.actorId());
        report.setDecidedAt(Instant.now());
        report.setDecisionComment(comment);
        report.addHistory(HistoryAction.REJECTED, previous, ExpenseStatus.REJECTED, request.actorId(), comment);
        return ExpenseReportResponse.from(expenseReportRepository.saveAndFlush(report));
    }

    @Transactional
    public ExpenseReportResponse reimburse(UUID id, WorkflowActionRequest request) {
        ExpenseReport report = getReport(id);
        if (report.getStatus() != ExpenseStatus.APPROVED) {
            throw new InvalidStateTransitionException("reimburse", report.getStatus());
        }
        requireDistinctActor(report, request.actorId(), "reimburse");
        ExpenseStatus previous = report.getStatus();
        report.setStatus(ExpenseStatus.REIMBURSED);
        report.setReimbursedBy(request.actorId());
        report.setReimbursedAt(Instant.now());
        report.addHistory(HistoryAction.REIMBURSED, previous, ExpenseStatus.REIMBURSED,
                request.actorId(), normalizeComment(request.comment()));
        return ExpenseReportResponse.from(expenseReportRepository.saveAndFlush(report));
    }

    @Transactional(readOnly = true)
    public List<ReportHistoryResponse> findHistory(UUID id) {
        ExpenseReport report = getReport(id);
        return report.getHistory().stream()
                .map(ReportHistoryResponse::from)
                .toList();
    }

    private ExpenseReport getReport(UUID id) {
        return expenseReportRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Expense report", id));
    }

    private ExpenseItem getItem(ExpenseReport report, UUID itemId) {
        return report.getItems().stream()
                .filter(item -> item.getId().equals(itemId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Expense item", itemId));
    }

    private void requireEditable(ExpenseReport report, String action) {
        if (!report.isEditable()) {
            throw new InvalidStateTransitionException(action, report.getStatus());
        }
    }

    private Employee requireEmployee(UUID employeeId) {
        return employeeRepository.findById(employeeId)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", employeeId));
    }

    private void requireActor(UUID actorId) {
        requireEmployee(actorId);
    }

    private void requireDistinctActor(ExpenseReport report, UUID actorId, String action) {
        requireEmployee(actorId);
        if (report.getEmployeeId().equals(actorId)) {
            throw new ForbiddenActionException("The report owner cannot " + action + " their own report");
        }
    }

    private String normalizeComment(String comment) {
        if (comment == null) {
            return null;
        }
        String trimmed = comment.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
