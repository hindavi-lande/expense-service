package com.example.expense.service;

import com.example.expense.config.ExpensePolicyProperties;
import com.example.expense.dto.ExpenseViolationCode;
import com.example.expense.dto.ExpenseViolationResponse;
import com.example.expense.entity.ExpenseCategory;
import com.example.expense.entity.ExpenseItem;
import com.example.expense.entity.ExpenseReport;
import com.example.expense.exception.ExpensePolicyViolationException;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Component
public class ExpensePolicy {

    private final ExpensePolicyProperties properties;

    public ExpensePolicy(ExpensePolicyProperties properties) {
        this.properties = properties;
    }

    public List<ExpenseViolationResponse> evaluateItem(ExpenseCategory category, BigDecimal amount) {
        return evaluateItem(category, amount, null, null);
    }

    public List<ExpenseViolationResponse> evaluateItem(ExpenseCategory category, BigDecimal amount,
                                                       String receiptReference, UUID itemId) {
        List<ExpenseViolationResponse> violations = new ArrayList<>();
        if (category == null || amount == null) {
            return violations;
        }
        BigDecimal limit = properties.getPerItemLimit(category);
        if (limit != null && amount.compareTo(limit) > 0) {
            violations.add(new ExpenseViolationResponse(
                    ExpenseViolationCode.PER_ITEM_LIMIT_EXCEEDED,
                    "Item amount " + amount + " exceeds the policy limit of " + limit + " for " + category,
                    itemId,
                    category,
                    "amount",
                    amount,
                    limit
            ));
        }
        BigDecimal receiptThreshold = properties.getReceiptRequiredThreshold();
        if (receiptThreshold != null
                && amount.compareTo(receiptThreshold) >= 0
                && isBlank(receiptReference)) {
            violations.add(new ExpenseViolationResponse(
                    ExpenseViolationCode.RECEIPT_REQUIRED,
                    "A receipt reference is required for " + category + " items of at least "
                            + receiptThreshold,
                    itemId,
                    category,
                    "receiptReference",
                    amount,
                    receiptThreshold
            ));
        }
        return violations;
    }

    public List<ExpenseViolationResponse> evaluateReport(ExpenseReport report) {
        List<ExpenseViolationResponse> violations = new ArrayList<>();
        List<ExpenseItem> items = report.getItems();
        if (items == null || items.isEmpty()) {
            violations.add(new ExpenseViolationResponse(
                    ExpenseViolationCode.EMPTY_REPORT,
                    "An expense report must contain at least one item before submission",
                    null,
                    null,
                    "items",
                    BigDecimal.ZERO,
                    BigDecimal.ONE
            ));
            return violations;
        }
        BigDecimal total = BigDecimal.ZERO;
        for (ExpenseItem item : items) {
            violations.addAll(evaluateItem(
                    item.getCategory(),
                    item.getAmount(),
                    item.getReceiptReference(),
                    item.getId()
            ));
            if (item.getAmount() != null) {
                total = total.add(item.getAmount());
            }
        }
        BigDecimal reportTotalLimit = properties.getReportTotalLimit();
        if (reportTotalLimit != null && total.compareTo(reportTotalLimit) > 0) {
            violations.add(new ExpenseViolationResponse(
                    ExpenseViolationCode.REPORT_TOTAL_LIMIT_EXCEEDED,
                    "Report total " + total + " exceeds the policy limit of " + reportTotalLimit,
                    null,
                    null,
                    "totalAmount",
                    total,
                    reportTotalLimit
            ));
        }
        return violations;
    }

    public void validateItem(ExpenseCategory category, BigDecimal amount) {
        validateItem(category, amount, null, null);
    }

    public void validateItem(ExpenseCategory category, BigDecimal amount,
                             String receiptReference, UUID itemId) {
        throwIfViolations(evaluateItem(category, amount, receiptReference, itemId));
    }

    public void validateReport(ExpenseReport report) {
        throwIfViolations(evaluateReport(report));
    }

    private void throwIfViolations(List<ExpenseViolationResponse> violations) {
        if (!violations.isEmpty()) {
            throw new ExpensePolicyViolationException(violations);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
