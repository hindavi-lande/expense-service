package com.example.expense.service;

import com.example.expense.dto.ApprovalDelegationResponse;
import com.example.expense.dto.CreateApprovalDelegationRequest;
import com.example.expense.entity.ApprovalDelegation;
import com.example.expense.exception.BusinessRuleViolationException;
import com.example.expense.exception.ResourceNotFoundException;
import com.example.expense.repository.ApprovalDelegationRepository;
import com.example.expense.repository.EmployeeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
public class ApprovalDelegationService {

    private final ApprovalDelegationRepository approvalDelegationRepository;
    private final EmployeeRepository employeeRepository;

    public ApprovalDelegationService(ApprovalDelegationRepository approvalDelegationRepository,
                                     EmployeeRepository employeeRepository) {
        this.approvalDelegationRepository = approvalDelegationRepository;
        this.employeeRepository = employeeRepository;
    }

    @Transactional
    public ApprovalDelegationResponse create(CreateApprovalDelegationRequest request) {
        requireEmployee(request.delegatorId());
        requireEmployee(request.delegateId());
        if (request.delegatorId().equals(request.delegateId())) {
            throw new BusinessRuleViolationException("An employee cannot delegate approvals to themselves");
        }
        if (request.effectiveFrom().isAfter(request.effectiveTo())) {
            throw new BusinessRuleViolationException("Delegation effectiveFrom must not be after effectiveTo");
        }
        List<ApprovalDelegation> overlapping = approvalDelegationRepository.findActiveOverlapping(
                request.delegatorId(), request.effectiveFrom(), request.effectiveTo());
        if (!overlapping.isEmpty()) {
            throw new BusinessRuleViolationException(
                    "An active delegation already covers part of the requested date range");
        }
        ApprovalDelegation delegation = new ApprovalDelegation(
                request.delegatorId(),
                request.delegateId(),
                request.effectiveFrom(),
                request.effectiveTo()
        );
        return ApprovalDelegationResponse.from(approvalDelegationRepository.saveAndFlush(delegation));
    }

    @Transactional(readOnly = true)
    public List<ApprovalDelegationResponse> findAll(UUID delegatorId, UUID delegateId, LocalDate effectiveOn) {
        return approvalDelegationRepository.search(delegatorId, delegateId, effectiveOn).stream()
                .map(ApprovalDelegationResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public ApprovalDelegationResponse findById(UUID id) {
        return ApprovalDelegationResponse.from(getDelegation(id));
    }

    @Transactional
    public void revoke(UUID id) {
        ApprovalDelegation delegation = getDelegation(id);
        delegation.revoke();
        approvalDelegationRepository.saveAndFlush(delegation);
    }

    @Transactional(readOnly = true)
    public boolean isActiveDelegate(UUID delegatorId, UUID delegateId, LocalDate onDate) {
        return !approvalDelegationRepository.findActiveDelegations(delegatorId, delegateId, onDate).isEmpty();
    }

    private ApprovalDelegation getDelegation(UUID id) {
        return approvalDelegationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Approval delegation", id));
    }

    private void requireEmployee(UUID employeeId) {
        if (!employeeRepository.existsById(employeeId)) {
            throw new ResourceNotFoundException("Employee", employeeId);
        }
    }
}
