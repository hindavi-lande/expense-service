package com.example.expense.controller;

import com.example.expense.dto.CreateDepartmentBudgetRequest;
import com.example.expense.dto.DepartmentBudgetResponse;
import com.example.expense.dto.UpdateDepartmentBudgetRequest;
import com.example.expense.service.DepartmentBudgetService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/department-budgets")
public class DepartmentBudgetController {

    private final DepartmentBudgetService departmentBudgetService;

    public DepartmentBudgetController(DepartmentBudgetService departmentBudgetService) {
        this.departmentBudgetService = departmentBudgetService;
    }

    @PostMapping
    public ResponseEntity<DepartmentBudgetResponse> create(
            @Valid @RequestBody CreateDepartmentBudgetRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(departmentBudgetService.create(request));
    }

    @GetMapping
    public List<DepartmentBudgetResponse> findAll(
            @RequestParam(required = false) String department,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate activeOn) {
        return departmentBudgetService.findAll(department, activeOn);
    }

    @GetMapping("/{id}")
    public DepartmentBudgetResponse findById(@PathVariable UUID id) {
        return departmentBudgetService.findById(id);
    }

    @PutMapping("/{id}")
    public DepartmentBudgetResponse update(@PathVariable UUID id,
                                           @Valid @RequestBody UpdateDepartmentBudgetRequest request) {
        return departmentBudgetService.update(id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        departmentBudgetService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
