package com.example.expense.repository;

import com.example.expense.entity.ExpenseReport;
import com.example.expense.entity.ExpenseStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ExpenseReportRepository extends JpaRepository<ExpenseReport, UUID> {

    List<ExpenseReport> findAllByOrderByCreatedAtDesc();

    List<ExpenseReport> findByEmployeeIdOrderByCreatedAtDesc(UUID employeeId);

    List<ExpenseReport> findByStatusOrderByCreatedAtDesc(ExpenseStatus status);

    List<ExpenseReport> findByEmployeeIdAndStatusOrderByCreatedAtDesc(UUID employeeId, ExpenseStatus status);
}
