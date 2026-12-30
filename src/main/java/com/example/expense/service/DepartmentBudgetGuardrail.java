package com.example.expense.service;

import com.example.expense.entity.BudgetUtilizationStatus;
import com.example.expense.entity.DepartmentBudget;
import com.example.expense.entity.Employee;
import com.example.expense.entity.ExpenseItem;
import com.example.expense.entity.ExpenseReport;
import com.example.expense.entity.ExpenseStatus;
import com.example.expense.exception.BusinessRuleViolationException;
import com.example.expense.repository.DepartmentBudgetRepository;
import com.example.expense.repository.EmployeeRepository;
import com.example.expense.repository.ExpenseItemRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

@Component
public class DepartmentBudgetGuardrail {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final Set<ExpenseStatus> COMMITTED_STATUSES =
            EnumSet.of(ExpenseStatus.SUBMITTED, ExpenseStatus.APPROVED, ExpenseStatus.REIMBURSED);

    private final DepartmentBudgetRepository departmentBudgetRepository;
    private final EmployeeRepository employeeRepository;
    private final ExpenseItemRepository expenseItemRepository;

    public DepartmentBudgetGuardrail(DepartmentBudgetRepository departmentBudgetRepository,
                                     EmployeeRepository employeeRepository,
                                     ExpenseItemRepository expenseItemRepository) {
        this.departmentBudgetRepository = departmentBudgetRepository;
        this.employeeRepository = employeeRepository;
        this.expenseItemRepository = expenseItemRepository;
    }

    @Transactional(readOnly = true)
    public BudgetUtilization calculateUtilization(DepartmentBudget budget) {
        BigDecimal spent = committedSpend(budget);
        return utilization(budget, spent);
    }

    @Transactional
    public void validateProjectedSpend(UUID employeeId, ExpenseReport currentReport,
                                       LocalDate expenseDate, BigDecimal proposedAmount,
                                       UUID excludeItemId) {
        if (employeeId == null || expenseDate == null || proposedAmount == null) {
            return;
        }
        Employee employee = employeeRepository.findById(employeeId).orElse(null);
        if (employee == null || isBlank(employee.getDepartment())) {
            return;
        }
        DepartmentBudget budget = departmentBudgetRepository
                .findCoveringActiveBudgetForUpdate(normalize(employee.getDepartment()), expenseDate)
                .orElse(null);
        if (budget == null) {
            return;
        }
        BigDecimal committed = committedSpend(budget);
        BigDecimal existingInReport = sumEditableReportItemsWithinPeriod(currentReport, budget, excludeItemId);
        BigDecimal projected = committed.add(existingInReport).add(proposedAmount);
        if (projected.compareTo(budget.getBudgetAmount()) > 0) {
            BigDecimal remaining = budget.getBudgetAmount().subtract(projected);
            throw new BusinessRuleViolationException(
                    "Expense would exceed the department budget for " + budget.getDepartment()
                            + " for period " + budget.getPeriodStart() + " to " + budget.getPeriodEnd()
                            + ". Remaining budget: " + remaining.setScale(2, RoundingMode.HALF_UP));
        }
    }

    public BudgetUtilization utilization(DepartmentBudget budget, BigDecimal spentAmount) {
        BigDecimal budgetAmount = budget.getBudgetAmount();
        BigDecimal spent = spentAmount == null ? BigDecimal.ZERO : spentAmount;
        BigDecimal remaining = budgetAmount.subtract(spent);
        BigDecimal utilizationPercent = budgetAmount.compareTo(BigDecimal.ZERO) == 0
                ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : spent.multiply(HUNDRED).divide(budgetAmount, 2, RoundingMode.HALF_UP);
        BigDecimal threshold = budget.getWarningThresholdPercent() == null
                ? DepartmentBudget.DEFAULT_WARNING_THRESHOLD_PERCENT
                : budget.getWarningThresholdPercent();
        BudgetUtilizationStatus status;
        if (spent.compareTo(budgetAmount) > 0) {
            status = BudgetUtilizationStatus.EXCEEDED;
        } else if (spent.multiply(HUNDRED).compareTo(budgetAmount.multiply(threshold)) >= 0) {
            status = BudgetUtilizationStatus.WARNING;
        } else {
            status = BudgetUtilizationStatus.WITHIN_BUDGET;
        }
        return new BudgetUtilization(spent.setScale(2, RoundingMode.HALF_UP),
                remaining.setScale(2, RoundingMode.HALF_UP), utilizationPercent, status);
    }

    public BigDecimal committedSpend(DepartmentBudget budget) {
        BigDecimal sum = expenseItemRepository.sumCommittedSpendByDepartmentAndPeriod(
                normalize(budget.getDepartment()),
                COMMITTED_STATUSES,
                budget.getPeriodStart(),
                budget.getPeriodEnd());
        return sum == null ? BigDecimal.ZERO : sum;
    }

    private BigDecimal sumEditableReportItemsWithinPeriod(ExpenseReport report, DepartmentBudget budget,
                                                          UUID excludeItemId) {
        if (report == null || COMMITTED_STATUSES.contains(report.getStatus())) {
            return BigDecimal.ZERO;
        }
        return report.getItems().stream()
                .filter(item -> excludeItemId == null || !excludeItemId.equals(item.getId()))
                .filter(item -> covers(budget, item.getExpenseDate()))
                .map(ExpenseItem::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private boolean covers(DepartmentBudget budget, LocalDate date) {
        return date != null
                && !date.isBefore(budget.getPeriodStart())
                && !date.isAfter(budget.getPeriodEnd());
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static String normalize(String department) {
        return department == null ? null : department.trim();
    }

    public record BudgetUtilization(
            BigDecimal spentAmount,
            BigDecimal remainingAmount,
            BigDecimal utilizationPercent,
            BudgetUtilizationStatus status
    ) {
    }
}
