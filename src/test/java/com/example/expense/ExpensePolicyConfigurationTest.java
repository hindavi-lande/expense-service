package com.example.expense;

import com.example.expense.config.ExpensePolicyProperties;
import com.example.expense.dto.ExpenseViolationCode;
import com.example.expense.dto.ExpenseViolationResponse;
import com.example.expense.entity.ExpenseCategory;
import com.example.expense.entity.ExpenseItem;
import com.example.expense.entity.ExpenseReport;
import com.example.expense.service.ExpensePolicy;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "expense.policy.per-item-limits.meals=250.00",
        "expense.policy.report-total-limit=1000.00",
        "expense.policy.receipt-required-threshold=50.00"
})
class ExpensePolicyConfigurationTest {

    private final ApplicationContextRunner propertiesContextRunner = new ApplicationContextRunner()
            .withUserConfiguration(PolicyPropertiesConfiguration.class);

    @Autowired
    private ExpensePolicy expensePolicy;

    @Autowired
    private ExpensePolicyProperties properties;

    @Test
    void overriddenLimitsAreAppliedWhileOtherDefaultsRemain() {
        assertThat(properties.getPerItemLimit(ExpenseCategory.MEALS)).isEqualByComparingTo("250.00");
        assertThat(properties.getPerItemLimit(ExpenseCategory.TRAVEL)).isEqualByComparingTo("1000.00");
        assertThat(properties.getPerItemLimit(ExpenseCategory.LODGING)).isEqualByComparingTo("500.00");
        assertThat(properties.getPerItemLimit(ExpenseCategory.TRANSPORT)).isEqualByComparingTo("300.00");
        assertThat(properties.getPerItemLimit(ExpenseCategory.SUPPLIES)).isEqualByComparingTo("200.00");
        assertThat(properties.getPerItemLimit(ExpenseCategory.OTHER)).isEqualByComparingTo("150.00");

        assertThat(expensePolicy.evaluateItem(ExpenseCategory.MEALS, new BigDecimal("250.00"), "RCPT-1", null))
                .isEmpty();
        assertThat(expensePolicy.evaluateItem(ExpenseCategory.MEALS, new BigDecimal("250.01"), "RCPT-1", null))
                .extracting(ExpenseViolationResponse::code)
                .containsExactly(ExpenseViolationCode.PER_ITEM_LIMIT_EXCEEDED);

        // Default category limit still applies to a category that was not overridden.
        assertThat(expensePolicy.evaluateItem(ExpenseCategory.OTHER, new BigDecimal("150.00"), "RCPT-2", null))
                .isEmpty();
        assertThat(expensePolicy.evaluateItem(ExpenseCategory.OTHER, new BigDecimal("150.01"), "RCPT-2", null))
                .extracting(ExpenseViolationResponse::code)
                .containsExactly(ExpenseViolationCode.PER_ITEM_LIMIT_EXCEEDED);
    }

    @Test
    void receiptThresholdAndReportTotalLimitFromPropertiesAreApplied() {
        ExpenseItem itemWithoutReceipt = new ExpenseItem(ExpenseCategory.MEALS, "Lunch",
                new BigDecimal("50.00"), LocalDate.of(2026, 12, 15), null);
        ExpenseReport smallReport = new ExpenseReport(UUID.randomUUID(), "Small report");
        smallReport.addItem(itemWithoutReceipt);

        assertThat(expensePolicy.evaluateReport(smallReport))
                .extracting(ExpenseViolationResponse::code)
                .containsExactly(ExpenseViolationCode.RECEIPT_REQUIRED);

        ExpenseItem travel = new ExpenseItem(ExpenseCategory.TRAVEL, "Flights",
                new BigDecimal("900.00"), LocalDate.of(2026, 12, 15), "RCPT-1");
        ExpenseItem lodging = new ExpenseItem(ExpenseCategory.LODGING, "Hotel",
                new BigDecimal("200.00"), LocalDate.of(2026, 12, 15), "RCPT-2");
        ExpenseReport largeReport = new ExpenseReport(UUID.randomUUID(), "Large report");
        largeReport.addItem(travel);
        largeReport.addItem(lodging);

        assertThat(expensePolicy.evaluateReport(largeReport))
                .extracting(ExpenseViolationResponse::code)
                .containsExactly(ExpenseViolationCode.REPORT_TOTAL_LIMIT_EXCEEDED);
    }

    @Test
    void missingConfigurationFallsBackToDefaultLimitsAndLeavesOptionalRulesDisabled() {
        propertiesContextRunner.run(context -> {
            assertThat(context).hasNotFailed();
            ExpensePolicyProperties loaded = context.getBean(ExpensePolicyProperties.class);
            assertThat(loaded.getPerItemLimit(ExpenseCategory.TRAVEL)).isEqualByComparingTo("1000.00");
            assertThat(loaded.getPerItemLimit(ExpenseCategory.LODGING)).isEqualByComparingTo("500.00");
            assertThat(loaded.getPerItemLimit(ExpenseCategory.MEALS)).isEqualByComparingTo("100.00");
            assertThat(loaded.getPerItemLimit(ExpenseCategory.TRANSPORT)).isEqualByComparingTo("300.00");
            assertThat(loaded.getPerItemLimit(ExpenseCategory.SUPPLIES)).isEqualByComparingTo("200.00");
            assertThat(loaded.getPerItemLimit(ExpenseCategory.OTHER)).isEqualByComparingTo("150.00");
            assertThat(loaded.getReportTotalLimit()).isNull();
            assertThat(loaded.getReceiptRequiredThreshold()).isNull();
        });
    }

    @Test
    void negativePerItemLimitFailsStartupWithClearMessage() {
        propertiesContextRunner
                .withPropertyValues("expense.policy.per-item-limits.meals=-1.00")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(rootCause(context.getStartupFailure()).getMessage())
                            .contains("per-item limit")
                            .contains("MEALS")
                            .contains("must not be negative");
                });
    }

    @Test
    void negativeOptionalThresholdsFailStartupWithClearMessage() {
        propertiesContextRunner
                .withPropertyValues("expense.policy.report-total-limit=-5.00")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(rootCause(context.getStartupFailure()).getMessage())
                            .contains("report total limit")
                            .contains("must not be negative");
                });

        propertiesContextRunner
                .withPropertyValues("expense.policy.receipt-required-threshold=-0.01")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(rootCause(context.getStartupFailure()).getMessage())
                            .contains("receipt required threshold")
                            .contains("must not be negative");
                });
    }

    private static Throwable rootCause(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current;
    }

    @EnableConfigurationProperties(ExpensePolicyProperties.class)
    static class PolicyPropertiesConfiguration {
    }
}
