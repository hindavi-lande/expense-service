package com.example.expense.controller;

import com.example.expense.dto.ApprovalDelegationResponse;
import com.example.expense.dto.CreateApprovalDelegationRequest;
import com.example.expense.service.ApprovalDelegationService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/approval-delegations")
public class ApprovalDelegationController {

    private final ApprovalDelegationService approvalDelegationService;

    public ApprovalDelegationController(ApprovalDelegationService approvalDelegationService) {
        this.approvalDelegationService = approvalDelegationService;
    }

    @PostMapping
    public ResponseEntity<ApprovalDelegationResponse> create(
            @Valid @RequestBody CreateApprovalDelegationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(approvalDelegationService.create(request));
    }

    @GetMapping
    public List<ApprovalDelegationResponse> findAll(
            @RequestParam(required = false) UUID delegatorId,
            @RequestParam(required = false) UUID delegateId,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate effectiveOn) {
        return approvalDelegationService.findAll(delegatorId, delegateId, effectiveOn);
    }

    @GetMapping("/{id}")
    public ApprovalDelegationResponse findById(@PathVariable UUID id) {
        return approvalDelegationService.findById(id);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> revoke(@PathVariable UUID id) {
        approvalDelegationService.revoke(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/revoke")
    public ResponseEntity<Void> revokePost(@PathVariable UUID id) {
        approvalDelegationService.revoke(id);
        return ResponseEntity.noContent().build();
    }
}
