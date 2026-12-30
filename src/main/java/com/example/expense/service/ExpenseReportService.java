package com.example.expense.service;

import com.example.expense.dto.CreateExpenseReportRequest;
import com.example.expense.dto.ExpenseItemRequest;
import com.example.expense.dto.ExpenseItemResponse;
import com.example.expense.dto.ExpenseReportResponse;
import com.example.expense.dto.ReportHistoryResponse;
import com.example.expense.dto.SubmitExpenseReportRequest;
import com.example.expense.dto.UpdateExpenseReportRequest;
import com.example.expense.dto.WorkflowActionRequest;
import com.example.expense.entity.ApprovalStageStatus;
import com.example.expense.entity.Employee;
import com.example.expense.entity.ExpenseApprovalStage;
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
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class ExpenseReportService {

    private final ExpenseReportRepository expenseReportRepository;
    private final ExpenseItemRepository expenseItemRepository;
    private final EmployeeRepository employeeRepository;
    private final ExpensePolicy expensePolicy;
    private final ApprovalDelegationService approvalDelegationService;

    public ExpenseReportService(ExpenseReportRepository expenseReportRepository,
                                ExpenseItemRepository expenseItemRepository,
                                EmployeeRepository employeeRepository,
                                ExpensePolicy expensePolicy,
                                ApprovalDelegationService approvalDelegationService) {
        this.expenseReportRepository = expenseReportRepository;
        this.expenseItemRepository = expenseItemRepository;
        this.employeeRepository = employeeRepository;
        this.expensePolicy = expensePolicy;
        this.approvalDelegationService = approvalDelegationService;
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
    public ExpenseReportResponse submit(UUID id, SubmitExpenseReportRequest request) {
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
        List<UUID> approverIds = resolveApprovers(report, request.approverIds());
        ExpenseStatus previous = report.getStatus();
        report.setStatus(ExpenseStatus.SUBMITTED);
        report.setSubmittedAt(Instant.now());
        report.setDecidedBy(null);
        report.setDecidedAt(null);
        report.setDecisionComment(null);
        report.setReimbursedBy(null);
        report.setReimbursedAt(null);
        report.clearApprovalStages();
        if (approverIds.isEmpty()) {
            report.addApprovalStage(1, null);
        } else {
            int stageOrder = 1;
            for (UUID approverId : approverIds) {
                report.addApprovalStage(stageOrder++, approverId);
            }
        }
        report.addHistory(HistoryAction.SUBMITTED, previous, ExpenseStatus.SUBMITTED, request.actorId(), request.comment());
        return ExpenseReportResponse.from(expenseReportRepository.saveAndFlush(report));
    }

    @Transactional
    public ExpenseReportResponse approve(UUID id, WorkflowActionRequest request) {
        ExpenseReport report = getReport(id);
        if (report.getStatus() != ExpenseStatus.SUBMITTED) {
            throw new InvalidStateTransitionException("approve", report.getStatus());
        }
        requireActor(request.actorId());
        ExpenseApprovalStage stage = currentStage(report, "approve");
        requireStageAuthorization(report, stage, request.actorId(), "approve");
        String comment = normalizeComment(request.comment());
        UUID onBehalfOf = resolveOnBehalfOf(stage, request.actorId());
        Instant now = Instant.now();
        stage.recordAction(ApprovalStageStatus.APPROVED, request.actorId(), onBehalfOf, now, comment);
        boolean finalStage = report.findCurrentPendingStage().isEmpty();
        ExpenseStatus previous = report.getStatus();
        ExpenseStatus nextStatus = finalStage ? ExpenseStatus.APPROVED : ExpenseStatus.SUBMITTED;
        if (finalStage) {
            report.setStatus(ExpenseStatus.APPROVED);
            report.setDecidedBy(request.actorId());
            report.setDecidedAt(now);
            report.setDecisionComment(comment);
        }
        report.addHistory(HistoryAction.APPROVED, previous, nextStatus, request.actorId(), comment,
                stage.getStageOrder(), onBehalfOf);
        return ExpenseReportResponse.from(expenseReportRepository.saveAndFlush(report));
    }

    @Transactional
    public ExpenseReportResponse reject(UUID id, WorkflowActionRequest request) {
        ExpenseReport report = getReport(id);
        if (report.getStatus() != ExpenseStatus.SUBMITTED) {
            throw new InvalidStateTransitionException("reject", report.getStatus());
        }
        requireActor(request.actorId());
        ExpenseApprovalStage stage = currentStage(report, "reject");
        requireStageAuthorization(report, stage, request.actorId(), "reject");
        String comment = normalizeComment(request.comment());
        if (comment == null) {
            throw new BusinessRuleViolationException("A rejection comment is required");
        }
        UUID onBehalfOf = resolveOnBehalfOf(stage, request.actorId());
        Instant now = Instant.now();
        stage.recordAction(ApprovalStageStatus.REJECTED, request.actorId(), onBehalfOf, now, comment);
        ExpenseStatus previous = report.getStatus();
        report.setStatus(ExpenseStatus.REJECTED);
        report.setDecidedBy(request.actorId());
        report.setDecidedAt(now);
        report.setDecisionComment(comment);
        report.addHistory(HistoryAction.REJECTED, previous, ExpenseStatus.REJECTED, request.actorId(), comment,
                stage.getStageOrder(), onBehalfOf);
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

    private List<UUID> resolveApprovers(ExpenseReport report, List<UUID> requestedApproverIds) {
        if (requestedApproverIds == null || requestedApproverIds.isEmpty()) {
            return List.of();
        }
        Set<UUID> seen = new HashSet<>();
        for (UUID approverId : requestedApproverIds) {
            if (approverId == null) {
                throw new BusinessRuleViolationException("Approver id must not be null");
            }
            requireEmployee(approverId);
            if (report.getEmployeeId().equals(approverId)) {
                throw new BusinessRuleViolationException("The report owner cannot be an approver on their own report");
            }
            if (!seen.add(approverId)) {
                throw new BusinessRuleViolationException("Duplicate approver " + approverId + " is not allowed");
            }
        }
        return requestedApproverIds;
    }

    private ExpenseApprovalStage currentStage(ExpenseReport report, String action) {
        return report.findCurrentPendingStage().orElseGet(() -> {
            if (report.getApprovalStages().isEmpty()) {
                return report.addApprovalStage(1, null);
            }
            throw new BusinessRuleViolationException("No pending approval stage to " + action);
        });
    }

    private void requireStageAuthorization(ExpenseReport report, ExpenseApprovalStage stage,
                                           UUID actorId, String action) {
        if (report.getEmployeeId().equals(actorId)) {
            throw new ForbiddenActionException("The report owner cannot " + action + " their own report");
        }
        UUID assignedApproverId = stage.getAssignedApproverId();
        if (assignedApproverId == null || assignedApproverId.equals(actorId)) {
            return;
        }
        if (approvalDelegationService.isActiveDelegate(assignedApproverId, actorId, LocalDate.now())) {
            return;
        }
        throw new ForbiddenActionException(
                "Only the assigned approver or an active delegate can " + action + " this approval stage");
    }

    private UUID resolveOnBehalfOf(ExpenseApprovalStage stage, UUID actorId) {
        UUID assignedApproverId = stage.getAssignedApproverId();
        if (assignedApproverId != null && !assignedApproverId.equals(actorId)) {
            return assignedApproverId;
        }
        return null;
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
