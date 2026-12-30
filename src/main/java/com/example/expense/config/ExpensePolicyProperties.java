package com.example.expense.config;

import com.example.expense.entity.ExpenseCategory;
import jakarta.annotation.PostConstruct;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.Map;

@ConfigurationProperties(prefix = "expense.policy")
public class ExpensePolicyProperties {

    private static final Map<ExpenseCategory, BigDecimal> DEFAULT_PER_ITEM_LIMITS = defaultPerItemLimits();

    /**
     * Per-category per-item monetary limits. Pre-populated with the default limits so that
     * missing configuration falls back to the defaults.
     */
    private Map<ExpenseCategory, BigDecimal> perItemLimits = new EnumMap<>(DEFAULT_PER_ITEM_LIMITS);

    /**
     * Optional maximum allowed total amount for a whole expense report. Unset by default.
     */
    private BigDecimal reportTotalLimit;

    /**
     * Optional amount threshold at or above which an item must reference a receipt. Unset by default.
     */
    private BigDecimal receiptRequiredThreshold;

    public Map<ExpenseCategory, BigDecimal> getPerItemLimits() {
        return perItemLimits;
    }

    public void setPerItemLimits(Map<ExpenseCategory, BigDecimal> perItemLimits) {
        if (perItemLimits != null) {
            this.perItemLimits.putAll(perItemLimits);
        }
    }

    public BigDecimal getReportTotalLimit() {
        return reportTotalLimit;
    }

    public void setReportTotalLimit(BigDecimal reportTotalLimit) {
        this.reportTotalLimit = reportTotalLimit;
    }

    public BigDecimal getReceiptRequiredThreshold() {
        return receiptRequiredThreshold;
    }

    public void setReceiptRequiredThreshold(BigDecimal receiptRequiredThreshold) {
        this.receiptRequiredThreshold = receiptRequiredThreshold;
    }

    public BigDecimal getPerItemLimit(ExpenseCategory category) {
        return perItemLimits.get(category);
    }

    @PostConstruct
    void validate() {
        for (ExpenseCategory category : ExpenseCategory.values()) {
            BigDecimal limit = perItemLimits.get(category);
            if (limit == null) {
                throw new IllegalStateException(
                        "Expense policy per-item limit must be configured for category " + category);
            }
            if (limit.signum() < 0) {
                throw new IllegalStateException(
                        "Expense policy per-item limit for " + category + " must not be negative: " + limit);
            }
        }
        if (reportTotalLimit != null && reportTotalLimit.signum() < 0) {
            throw new IllegalStateException(
                    "Expense policy report total limit must not be negative: " + reportTotalLimit);
        }
        if (receiptRequiredThreshold != null && receiptRequiredThreshold.signum() < 0) {
            throw new IllegalStateException(
                    "Expense policy receipt required threshold must not be negative: " + receiptRequiredThreshold);
        }
    }

    private static Map<ExpenseCategory, BigDecimal> defaultPerItemLimits() {
        Map<ExpenseCategory, BigDecimal> defaults = new EnumMap<>(ExpenseCategory.class);
        defaults.put(ExpenseCategory.TRAVEL, new BigDecimal("1000.00"));
        defaults.put(ExpenseCategory.LODGING, new BigDecimal("500.00"));
        defaults.put(ExpenseCategory.MEALS, new BigDecimal("100.00"));
        defaults.put(ExpenseCategory.TRANSPORT, new BigDecimal("300.00"));
        defaults.put(ExpenseCategory.SUPPLIES, new BigDecimal("200.00"));
        defaults.put(ExpenseCategory.OTHER, new BigDecimal("150.00"));
        return defaults;
    }
}
