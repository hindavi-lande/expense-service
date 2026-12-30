package com.example.expense.controller;

import com.example.expense.dto.CreateExpenseReportRequest;
import com.example.expense.dto.ExpenseItemRequest;
import com.example.expense.dto.ExpenseItemResponse;
import com.example.expense.dto.ExpenseReportResponse;
import com.example.expense.dto.ReportHistoryResponse;
import com.example.expense.dto.SubmitExpenseReportRequest;
import com.example.expense.dto.UpdateExpenseReportRequest;
import com.example.expense.dto.WorkflowActionRequest;
import com.example.expense.entity.ExpenseStatus;
import com.example.expense.service.ExpenseReportService;
import jakarta.validation.Valid;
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

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/expense-reports")
public class ExpenseReportController {

    private final ExpenseReportService expenseReportService;

    public ExpenseReportController(ExpenseReportService expenseReportService) {
        this.expenseReportService = expenseReportService;
    }

    @PostMapping
    public ResponseEntity<ExpenseReportResponse> create(
            @Valid @RequestBody CreateExpenseReportRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(expenseReportService.create(request));
    }

    @GetMapping
    public List<ExpenseReportResponse> findAll(
            @RequestParam(required = false) UUID employeeId,
            @RequestParam(required = false) ExpenseStatus status) {
        return expenseReportService.findAll(employeeId, status);
    }

    @GetMapping("/{id}")
    public ExpenseReportResponse findById(@PathVariable UUID id) {
        return expenseReportService.findById(id);
    }

    @PutMapping("/{id}")
    public ExpenseReportResponse updateTitle(@PathVariable UUID id,
                                             @Valid @RequestBody UpdateExpenseReportRequest request) {
        return expenseReportService.updateTitle(id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        expenseReportService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/items")
    public ResponseEntity<ExpenseItemResponse> addItem(@PathVariable UUID id,
                                                       @Valid @RequestBody ExpenseItemRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(expenseReportService.addItem(id, request));
    }

    @PutMapping("/{id}/items/{itemId}")
    public ExpenseItemResponse updateItem(@PathVariable UUID id, @PathVariable UUID itemId,
                                          @Valid @RequestBody ExpenseItemRequest request) {
        return expenseReportService.updateItem(id, itemId, request);
    }

    @DeleteMapping("/{id}/items/{itemId}")
    public ResponseEntity<Void> deleteItem(@PathVariable UUID id, @PathVariable UUID itemId) {
        expenseReportService.deleteItem(id, itemId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/submit")
    public ExpenseReportResponse submit(@PathVariable UUID id,
                                        @Valid @RequestBody SubmitExpenseReportRequest request) {
        return expenseReportService.submit(id, request);
    }

    @PostMapping("/{id}/approve")
    public ExpenseReportResponse approve(@PathVariable UUID id,
                                         @Valid @RequestBody WorkflowActionRequest request) {
        return expenseReportService.approve(id, request);
    }

    @PostMapping("/{id}/reject")
    public ExpenseReportResponse reject(@PathVariable UUID id,
                                        @Valid @RequestBody WorkflowActionRequest request) {
        return expenseReportService.reject(id, request);
    }

    @PostMapping("/{id}/reimburse")
    public ExpenseReportResponse reimburse(@PathVariable UUID id,
                                           @Valid @RequestBody WorkflowActionRequest request) {
        return expenseReportService.reimburse(id, request);
    }

    @GetMapping("/{id}/history")
    public List<ReportHistoryResponse> findHistory(@PathVariable UUID id) {
        return expenseReportService.findHistory(id);
    }
}
