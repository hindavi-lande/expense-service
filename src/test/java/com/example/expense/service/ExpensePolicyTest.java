package com.example.expense.service;

import com.example.expense.config.ExpensePolicyProperties;
import com.example.expense.dto.ExpenseViolationCode;
import com.example.expense.dto.ExpenseViolationResponse;
import com.example.expense.entity.ExpenseCategory;
import com.example.expense.entity.ExpenseItem;
import com.example.expense.entity.ExpenseReport;
import com.example.expense.exception.ExpensePolicyViolationException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class ExpensePolicyTest {

    private final ExpensePolicy policyWithDefaults = new ExpensePolicy(new ExpensePolicyProperties());

    private ExpenseItem item(ExpenseCategory category, String amount, String receiptReference) {
        return new ExpenseItem(category, "Test item", new BigDecimal(amount),
                LocalDate.of(2026, 12, 15), receiptReference);
    }

    private ExpenseReport reportWith(ExpenseItem... items) {
        ExpenseReport report = new ExpenseReport(UUID.randomUUID(), "Policy report");
        for (ExpenseItem item : items) {
            report.addItem(item);
        }
        return report;
    }

    @Test
    void amountEqualToConfiguredLimitPassesAndAmountAboveItIsFlagged() {
        assertThat(policyWithDefaults.evaluateItem(ExpenseCategory.MEALS, new BigDecimal("100.00")))
                .isEmpty();

        List<ExpenseViolationResponse> violations =
                policyWithDefaults.evaluateItem(ExpenseCategory.MEALS, new BigDecimal("100.01"));

        assertThat(violations).hasSize(1);
        ExpenseViolationResponse violation = violations.get(0);
        assertThat(violation.code()).isEqualTo(ExpenseViolationCode.PER_ITEM_LIMIT_EXCEEDED);
        assertThat(violation.itemId()).isNull();
        assertThat(violation.category()).isEqualTo(ExpenseCategory.MEALS);
        assertThat(violation.field()).isEqualTo("amount");
        assertThat(violation.actualValue()).isEqualByComparingTo("100.01");
        assertThat(violation.limitValue()).isEqualByComparingTo("100.00");
        assertThat(violation.message()).contains("100.01").contains("100.00").contains("MEALS");
    }

    @Test
    void configuredPerCategoryLimitOverridesDefault() {
        ExpensePolicyProperties properties = new ExpensePolicyProperties();
        properties.setPerItemLimits(Map.of(ExpenseCategory.MEALS, new BigDecimal("250.00")));
        ExpensePolicy policy = new ExpensePolicy(properties);

        assertThat(policy.evaluateItem(ExpenseCategory.MEALS, new BigDecimal("250.00"))).isEmpty();
        assertThat(policy.evaluateItem(ExpenseCategory.MEALS, new BigDecimal("250.01")))
                .extracting(ExpenseViolationResponse::code)
                .containsExactly(ExpenseViolationCode.PER_ITEM_LIMIT_EXCEEDED);

        // Categories not overridden keep their default limits.
        assertThat(policy.evaluateItem(ExpenseCategory.TRAVEL, new BigDecimal("1000.00"))).isEmpty();
        assertThat(policy.evaluateItem(ExpenseCategory.TRAVEL, new BigDecimal("1000.01")))
                .extracting(ExpenseViolationResponse::code)
                .containsExactly(ExpenseViolationCode.PER_ITEM_LIMIT_EXCEEDED);
    }

    @Test
    void receiptRuleIsOnlyEvaluatedWhenThresholdIsConfigured() {
        assertThat(policyWithDefaults.evaluateItem(
                ExpenseCategory.MEALS, new BigDecimal("60.00"), null, null)).isEmpty();

        ExpensePolicyProperties properties = new ExpensePolicyProperties();
        properties.setReceiptRequiredThreshold(new BigDecimal("25.00"));
        ExpensePolicy policy = new ExpensePolicy(properties);

        assertThat(policy.evaluateItem(ExpenseCategory.MEALS, new BigDecimal("24.99"), null, null))
                .isEmpty();
        assertThat(policy.evaluateItem(ExpenseCategory.MEALS, new BigDecimal("25.00"), null, null))
                .extracting(ExpenseViolationResponse::code)
                .containsExactly(ExpenseViolationCode.RECEIPT_REQUIRED);
        assertThat(policy.evaluateItem(
                ExpenseCategory.MEALS, new BigDecimal("25.00"), "RCPT-1", UUID.randomUUID()))
                .isEmpty();
        assertThat(policy.evaluateItem(ExpenseCategory.MEALS, new BigDecimal("25.00"), "   ", null))
                .extracting(ExpenseViolationResponse::code)
                .containsExactly(ExpenseViolationCode.RECEIPT_REQUIRED);
    }

    @Test
    void receiptViolationCarriesItemIdAndDetails() {
        ExpensePolicyProperties properties = new ExpensePolicyProperties();
        properties.setReceiptRequiredThreshold(new BigDecimal("25.00"));
        ExpensePolicy policy = new ExpensePolicy(properties);
        UUID itemId = UUID.randomUUID();

        List<ExpenseViolationResponse> violations = policy.evaluateItem(
                ExpenseCategory.MEALS, new BigDecimal("30.00"), null, itemId);

        assertThat(violations).hasSize(1);
        ExpenseViolationResponse violation = violations.get(0);
        assertThat(violation.code()).isEqualTo(ExpenseViolationCode.RECEIPT_REQUIRED);
        assertThat(violation.itemId()).isEqualTo(itemId);
        assertThat(violation.category()).isEqualTo(ExpenseCategory.MEALS);
        assertThat(violation.field()).isEqualTo("receiptReference");
        assertThat(violation.actualValue()).isEqualByComparingTo("30.00");
        assertThat(violation.limitValue()).isEqualByComparingTo("25.00");
    }

    @Test
    void reportEvaluationAggregatesAllViolationsInDeterministicOrderWithoutMutating() {
        ExpensePolicyProperties properties = new ExpensePolicyProperties();
        properties.setReceiptRequiredThreshold(new BigDecimal("40.00"));
        properties.setReportTotalLimit(new BigDecimal("100.00"));
        ExpensePolicy policy = new ExpensePolicy(properties);

        ExpenseItem meals = item(ExpenseCategory.MEALS, "150.00", null);
        ExpenseItem transport = item(ExpenseCategory.TRANSPORT, "50.00", null);
        ExpenseItem supplies = item(ExpenseCategory.SUPPLIES, "20.00", "RCPT-1");
        ExpenseReport report = reportWith(meals, transport, supplies);

        List<ExpenseViolationResponse> violations = policy.evaluateReport(report);

        assertThat(violations)
                .extracting(ExpenseViolationResponse::code)
                .containsExactly(
                        ExpenseViolationCode.PER_ITEM_LIMIT_EXCEEDED,
                        ExpenseViolationCode.RECEIPT_REQUIRED,
                        ExpenseViolationCode.RECEIPT_REQUIRED,
                        ExpenseViolationCode.REPORT_TOTAL_LIMIT_EXCEEDED
                );
        assertThat(violations)
                .extracting(ExpenseViolationResponse::category)
                .containsExactly(
                        ExpenseCategory.MEALS,
                        ExpenseCategory.MEALS,
                        ExpenseCategory.TRANSPORT,
                        null
                );
        ExpenseViolationResponse reportTotal = violations.get(3);
        assertThat(reportTotal.itemId()).isNull();
        assertThat(reportTotal.field()).isEqualTo("totalAmount");
        assertThat(reportTotal.actualValue()).isEqualByComparingTo("220.00");
        assertThat(reportTotal.limitValue()).isEqualByComparingTo("100.00");

        // Evaluation must not mutate the report or its items.
        assertThat(report.getItems()).containsExactly(meals, transport, supplies);
        assertThat(report.getStatus()).isNotNull();
        assertThat(meals.getAmount()).isEqualByComparingTo("150.00");
        assertThat(meals.getCategory()).isEqualTo(ExpenseCategory.MEALS);
        assertThat(meals.getReceiptReference()).isNull();
        assertThat(transport.getAmount()).isEqualByComparingTo("50.00");
        assertThat(supplies.getAmount()).isEqualByComparingTo("20.00");
    }

    @Test
    void reportTotalLimitIsOnlyEvaluatedWhenConfiguredAndBoundaryPasses() {
        ExpenseItem meals = item(ExpenseCategory.MEALS, "100.00", "RCPT-1");
        ExpenseItem other = item(ExpenseCategory.OTHER, "150.00", "RCPT-2");
        ExpenseReport report = reportWith(meals, other);

        assertThat(policyWithDefaults.evaluateReport(report)).isEmpty();

        ExpensePolicyProperties properties = new ExpensePolicyProperties();
        properties.setReportTotalLimit(new BigDecimal("250.00"));
        ExpensePolicy policy = new ExpensePolicy(properties);

        assertThat(policy.evaluateReport(report)).isEmpty();

        properties.setReportTotalLimit(new BigDecimal("249.99"));
        assertThat(policy.evaluateReport(report))
                .extracting(ExpenseViolationResponse::code)
                .containsExactly(ExpenseViolationCode.REPORT_TOTAL_LIMIT_EXCEEDED);
    }

    @Test
    void emptyReportProducesEmptyReportViolation() {
        ExpenseReport report = new ExpenseReport(UUID.randomUUID(), "Empty report");

        List<ExpenseViolationResponse> violations = policyWithDefaults.evaluateReport(report);

        assertThat(violations).hasSize(1);
        ExpenseViolationResponse violation = violations.get(0);
        assertThat(violation.code()).isEqualTo(ExpenseViolationCode.EMPTY_REPORT);
        assertThat(violation.itemId()).isNull();
        assertThat(violation.category()).isNull();
        assertThat(violation.field()).isEqualTo("items");
        assertThat(violation.actualValue()).isEqualByComparingTo("0");
        assertThat(violation.limitValue()).isEqualByComparingTo("1");
        assertThat(violation.message()).contains("at least one item");
    }

    @Test
    void validateItemCompatibilityWrapperThrowsStructuredException() {
        ExpensePolicyViolationException exception = catchThrowableOfType(
                () -> policyWithDefaults.validateItem(ExpenseCategory.MEALS, new BigDecimal("150.00")),
                ExpensePolicyViolationException.class);

        assertThat(exception).isNotNull();
        assertThat(exception.getViolations()).hasSize(1);
        ExpenseViolationResponse violation = exception.getViolations().get(0);
        assertThat(violation.code()).isEqualTo(ExpenseViolationCode.PER_ITEM_LIMIT_EXCEEDED);
        assertThat(exception.getMessage()).isEqualTo(violation.message());
    }

    @Test
    void exceptionExposesImmutableOrderedViolationsAndSummary() {
        ExpenseViolationResponse first = new ExpenseViolationResponse(
                ExpenseViolationCode.PER_ITEM_LIMIT_EXCEEDED, "first", null,
                ExpenseCategory.MEALS, "amount", new BigDecimal("120.00"), new BigDecimal("100.00"));
        ExpenseViolationResponse second = new ExpenseViolationResponse(
                ExpenseViolationCode.REPORT_TOTAL_LIMIT_EXCEEDED, "second", null,
                null, "totalAmount", new BigDecimal("300.00"), new BigDecimal("200.00"));

        ExpensePolicyViolationException exception =
                new ExpensePolicyViolationException(List.of(first, second));

        assertThat(exception.getViolations()).containsExactly(first, second);
        assertThat(exception.getMessage()).isEqualTo("first; second");
        assertThatThrownBy(() -> exception.getViolations().add(first))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
