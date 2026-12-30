package com.example.expense.service;

import com.example.expense.dto.CreateDepartmentBudgetRequest;
import com.example.expense.dto.DepartmentBudgetResponse;
import com.example.expense.dto.UpdateDepartmentBudgetRequest;
import com.example.expense.entity.DepartmentBudget;
import com.example.expense.exception.OverlappingBudgetException;
import com.example.expense.exception.ResourceNotFoundException;
import com.example.expense.repository.DepartmentBudgetRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
public class DepartmentBudgetService {

    private final DepartmentBudgetRepository departmentBudgetRepository;
    private final DepartmentBudgetGuardrail departmentBudgetGuardrail;

    public DepartmentBudgetService(DepartmentBudgetRepository departmentBudgetRepository,
                                   DepartmentBudgetGuardrail departmentBudgetGuardrail) {
        this.departmentBudgetRepository = departmentBudgetRepository;
        this.departmentBudgetGuardrail = departmentBudgetGuardrail;
    }

    @Transactional
    public DepartmentBudgetResponse create(CreateDepartmentBudgetRequest request) {
        String department = normalize(request.department());
        if (departmentBudgetRepository.existsActiveOverlapping(
                department, request.periodStart(), request.periodEnd())) {
            throw new OverlappingBudgetException(
                    "An active budget already overlaps the requested period for department '" + department + "'");
        }
        DepartmentBudget budget = new DepartmentBudget(
                department,
                request.periodStart(),
                request.periodEnd(),
                request.budgetAmount(),
                request.warningThresholdPercent());
        DepartmentBudget saved = departmentBudgetRepository.saveAndFlush(budget);
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<DepartmentBudgetResponse> findAll(String department, LocalDate activeOn) {
        String normalizedDepartment = department == null || department.trim().isEmpty()
                ? null
                : normalize(department);
        return departmentBudgetRepository.findByDeletedAtIsNullOrderByPeriodStartDesc().stream()
                .filter(budget -> normalizedDepartment == null
                        || normalize(budget.getDepartment()).equalsIgnoreCase(normalizedDepartment))
                .filter(budget -> activeOn == null
                        || (!activeOn.isBefore(budget.getPeriodStart())
                        && !activeOn.isAfter(budget.getPeriodEnd())))
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public DepartmentBudgetResponse findById(UUID id) {
        return toResponse(getActiveBudget(id));
    }

    @Transactional
    public DepartmentBudgetResponse update(UUID id, UpdateDepartmentBudgetRequest request) {
        DepartmentBudget budget = getActiveBudget(id);
        String department = normalize(request.department());
        if (departmentBudgetRepository.existsActiveOverlappingExcluding(
                department, request.periodStart(), request.periodEnd(), id)) {
            throw new OverlappingBudgetException(
                    "An active budget already overlaps the requested period for department '" + department + "'");
        }
        budget.setDepartment(department);
        budget.setPeriodStart(request.periodStart());
        budget.setPeriodEnd(request.periodEnd());
        budget.setBudgetAmount(request.budgetAmount());
        if (request.warningThresholdPercent() != null) {
            budget.setWarningThresholdPercent(request.warningThresholdPercent());
        }
        DepartmentBudget saved = departmentBudgetRepository.saveAndFlush(budget);
        return toResponse(saved);
    }

    @Transactional
    public void delete(UUID id) {
        DepartmentBudget budget = getActiveBudget(id);
        budget.setDeletedAt(Instant.now());
        departmentBudgetRepository.saveAndFlush(budget);
    }

    private DepartmentBudget getActiveBudget(UUID id) {
        return departmentBudgetRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new ResourceNotFoundException("Department budget", id));
    }

    private DepartmentBudgetResponse toResponse(DepartmentBudget budget) {
        return DepartmentBudgetResponse.from(budget, departmentBudgetGuardrail.calculateUtilization(budget));
    }

    private static String normalize(String department) {
        return department == null ? null : department.trim();
    }
}
