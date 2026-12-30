package com.example.expense.service;

import com.example.expense.dto.CreatePayoutBatchRequest;
import com.example.expense.dto.PayoutBatchResponse;
import com.example.expense.dto.WorkflowActionRequest;
import com.example.expense.entity.Employee;
import com.example.expense.entity.ExpenseReport;
import com.example.expense.entity.ExpenseStatus;
import com.example.expense.entity.HistoryAction;
import com.example.expense.entity.PayoutBatch;
import com.example.expense.entity.PayoutBatchItem;
import com.example.expense.entity.PayoutBatchStatus;
import com.example.expense.exception.BusinessRuleViolationException;
import com.example.expense.exception.ForbiddenActionException;
import com.example.expense.exception.IdempotencyConflictException;
import com.example.expense.exception.InvalidStateTransitionException;
import com.example.expense.exception.ResourceNotFoundException;
import com.example.expense.repository.EmployeeRepository;
import com.example.expense.repository.ExpenseReportRepository;
import com.example.expense.repository.PayoutBatchItemRepository;
import com.example.expense.repository.PayoutBatchRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

@Service
public class PayoutBatchService {

    private static final DateTimeFormatter REFERENCE_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final PayoutBatchRepository payoutBatchRepository;
    private final PayoutBatchItemRepository payoutBatchItemRepository;
    private final ExpenseReportRepository expenseReportRepository;
    private final EmployeeRepository employeeRepository;
    private final PayoutBatchCsvExporter csvExporter;
    private final TransactionTemplate transactionTemplate;

    public PayoutBatchService(PayoutBatchRepository payoutBatchRepository,
                              PayoutBatchItemRepository payoutBatchItemRepository,
                              ExpenseReportRepository expenseReportRepository,
                              EmployeeRepository employeeRepository,
                              PayoutBatchCsvExporter csvExporter,
                              PlatformTransactionManager transactionManager) {
        this.payoutBatchRepository = payoutBatchRepository;
        this.payoutBatchItemRepository = payoutBatchItemRepository;
        this.expenseReportRepository = expenseReportRepository;
        this.employeeRepository = employeeRepository;
        this.csvExporter = csvExporter;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public record CreateResult(PayoutBatchResponse batch, boolean replayed) {
    }

    public record CsvExport(String filename, String content) {
    }

    public CreateResult create(String idempotencyKey, CreatePayoutBatchRequest request) {
        requireIdempotencyKey(idempotencyKey);
        Set<UUID> uniqueReportIds = new LinkedHashSet<>(request.reportIds());
        if (uniqueReportIds.isEmpty()) {
            throw new IllegalArgumentException("At least one report id is required");
        }
        String fingerprint = fingerprint(request.actorId(), uniqueReportIds);

        var existing = payoutBatchRepository.findWithItemsByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return replay(existing.get(), fingerprint);
        }

        try {
            PayoutBatchResponse created = transactionTemplate.execute(status ->
                    persistNewBatch(idempotencyKey, fingerprint, request.actorId(), uniqueReportIds));
            return new CreateResult(created, false);
        } catch (DataIntegrityViolationException ex) {
            var winner = payoutBatchRepository.findWithItemsByIdempotencyKey(idempotencyKey)
                    .orElseThrow(() -> new IdempotencyConflictException(
                            "Idempotency-Key '" + idempotencyKey + "' conflicts with an existing payout batch"));
            return replay(winner, fingerprint);
        }
    }

    @Transactional
    public PayoutBatchResponse pay(UUID id, WorkflowActionRequest request) {
        PayoutBatch batch = payoutBatchRepository.findWithItemsById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Payout batch", id));
        if (batch.getStatus() == PayoutBatchStatus.PAID) {
            return PayoutBatchResponse.from(batch);
        }
        if (batch.getStatus() != PayoutBatchStatus.CREATED) {
            throw new InvalidStateTransitionException("pay a payout batch in status " + batch.getStatus());
        }
        requireEmployee(request.actorId());
        for (PayoutBatchItem item : batch.getItems()) {
            ExpenseReport report = item.getReport();
            if (report.getEmployeeId().equals(request.actorId())) {
                throw new ForbiddenActionException(
                        "The report owner cannot confirm payment for a batch containing their own report");
            }
        }
        Instant now = Instant.now();
        batch.setStatus(PayoutBatchStatus.PAID);
        batch.setPaidBy(request.actorId());
        batch.setPaidAt(now);
        String comment = normalizeComment(request.comment());
        for (PayoutBatchItem item : batch.getItems()) {
            ExpenseReport report = item.getReport();
            if (report.getStatus() != ExpenseStatus.APPROVED) {
                throw new InvalidStateTransitionException("reimburse", report.getStatus());
            }
            report.setStatus(ExpenseStatus.REIMBURSED);
            report.setReimbursedBy(request.actorId());
            report.setReimbursedAt(now);
            report.addHistory(HistoryAction.REIMBURSED, ExpenseStatus.APPROVED, ExpenseStatus.REIMBURSED,
                    request.actorId(), comment);
            item.setReimbursedAt(now);
        }
        PayoutBatch saved = payoutBatchRepository.saveAndFlush(batch);
        return PayoutBatchResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public CsvExport exportCsv(UUID id) {
        PayoutBatch batch = payoutBatchRepository.findWithItemsById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Payout batch", id));
        return new CsvExport(
                "payout-batch-" + batch.getReference() + ".csv",
                csvExporter.export(batch));
    }

    private PayoutBatchResponse persistNewBatch(String idempotencyKey, String fingerprint,
                                                UUID actorId, Set<UUID> reportIds) {
        requireEmployee(actorId);
        List<ExpenseReport> reports = reportIds.stream()
                .map(reportId -> expenseReportRepository.findById(reportId)
                        .orElseThrow(() -> new ResourceNotFoundException("Expense report", reportId)))
                .toList();
        for (ExpenseReport report : reports) {
            if (report.getStatus() != ExpenseStatus.APPROVED) {
                throw new BusinessRuleViolationException(
                        "Only APPROVED expense reports can be added to a payout batch; report "
                                + report.getId() + " is in status " + report.getStatus());
            }
            if (payoutBatchItemRepository.existsByReportId(report.getId())) {
                throw new InvalidStateTransitionException(
                        "Expense report " + report.getId() + " already belongs to a payout batch");
            }
        }

        PayoutBatch batch = new PayoutBatch(generateReference(), idempotencyKey, fingerprint, actorId);
        for (ExpenseReport report : reports) {
            Employee employee = requireEmployee(report.getEmployeeId());
            BigDecimal total = report.getItems().stream()
                    .map(item -> item.getAmount())
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            batch.addItem(new PayoutBatchItem(report, employee, total));
        }
        return PayoutBatchResponse.from(payoutBatchRepository.saveAndFlush(batch));
    }

    private CreateResult replay(PayoutBatch existing, String fingerprint) {
        if (!existing.getRequestFingerprint().equals(fingerprint)) {
            throw new IdempotencyConflictException(
                    "Idempotency-Key '" + existing.getIdempotencyKey()
                            + "' was already used with a different payout batch request");
        }
        return new CreateResult(PayoutBatchResponse.from(existing), true);
    }

    private void requireIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key header must not be blank");
        }
    }

    private Employee requireEmployee(UUID employeeId) {
        return employeeRepository.findById(employeeId)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", employeeId));
    }

    private String generateReference() {
        String datePart = LocalDate.now(ZoneOffset.UTC).format(REFERENCE_DATE);
        String reference;
        do {
            String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
            reference = "PB-" + datePart + "-" + suffix;
        } while (payoutBatchRepository.existsByReference(reference));
        return reference;
    }

    private String fingerprint(UUID actorId, Set<UUID> reportIds) {
        TreeSet<UUID> sorted = new TreeSet<>(reportIds);
        StringBuilder payload = new StringBuilder(actorId.toString());
        for (UUID reportId : sorted) {
            payload.append('|').append(reportId);
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(payload.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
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
