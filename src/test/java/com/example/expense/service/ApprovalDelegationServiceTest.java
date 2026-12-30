package com.example.expense.service;

import com.example.expense.dto.ApprovalDelegationResponse;
import com.example.expense.dto.CreateApprovalDelegationRequest;
import com.example.expense.entity.ApprovalDelegation;
import com.example.expense.exception.BusinessRuleViolationException;
import com.example.expense.exception.ResourceNotFoundException;
import com.example.expense.repository.ApprovalDelegationRepository;
import com.example.expense.repository.EmployeeRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ApprovalDelegationServiceTest {

    @Mock
    private ApprovalDelegationRepository approvalDelegationRepository;

    @Mock
    private EmployeeRepository employeeRepository;

    @InjectMocks
    private ApprovalDelegationService approvalDelegationService;

    private final UUID delegatorId = UUID.randomUUID();
    private final UUID delegateId = UUID.randomUUID();
    private final LocalDate effectiveFrom = LocalDate.of(2026, 12, 1);
    private final LocalDate effectiveTo = LocalDate.of(2026, 12, 10);

    @Test
    void createRejectsSelfDelegation() {
        when(employeeRepository.existsById(any(UUID.class))).thenReturn(true);
        CreateApprovalDelegationRequest request =
                new CreateApprovalDelegationRequest(delegatorId, delegatorId, effectiveFrom, effectiveTo);

        assertThatThrownBy(() -> approvalDelegationService.create(request))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("themselves");
        verify(approvalDelegationRepository, never()).findActiveOverlapping(any(), any(), any());
        verify(approvalDelegationRepository, never()).saveAndFlush(any());
    }

    @Test
    void createRejectsInvertedDateRange() {
        when(employeeRepository.existsById(any(UUID.class))).thenReturn(true);
        CreateApprovalDelegationRequest request =
                new CreateApprovalDelegationRequest(delegatorId, delegateId, effectiveTo, effectiveFrom);

        assertThatThrownBy(() -> approvalDelegationService.create(request))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("effectiveFrom");
        verify(approvalDelegationRepository, never()).findActiveOverlapping(any(), any(), any());
        verify(approvalDelegationRepository, never()).saveAndFlush(any());
    }

    @Test
    void createRejectsOverlappingActiveDelegation() {
        when(employeeRepository.existsById(any(UUID.class))).thenReturn(true);
        ApprovalDelegation existing = new ApprovalDelegation(delegatorId, delegateId, effectiveFrom, effectiveTo);
        when(approvalDelegationRepository.findActiveOverlapping(delegatorId, effectiveFrom, effectiveTo))
                .thenReturn(List.of(existing));
        CreateApprovalDelegationRequest request =
                new CreateApprovalDelegationRequest(delegatorId, delegateId, effectiveFrom, effectiveTo);

        assertThatThrownBy(() -> approvalDelegationService.create(request))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("already covers");
        verify(approvalDelegationRepository, never()).saveAndFlush(any());
    }

    @Test
    void createRejectsUnknownEmployee() {
        when(employeeRepository.existsById(delegatorId)).thenReturn(false);
        CreateApprovalDelegationRequest request =
                new CreateApprovalDelegationRequest(delegatorId, delegateId, effectiveFrom, effectiveTo);

        assertThatThrownBy(() -> approvalDelegationService.create(request))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(approvalDelegationRepository, never()).saveAndFlush(any());
    }

    @Test
    void createPersistsValidDelegation() {
        when(employeeRepository.existsById(any(UUID.class))).thenReturn(true);
        when(approvalDelegationRepository.findActiveOverlapping(delegatorId, effectiveFrom, effectiveTo))
                .thenReturn(List.of());
        when(approvalDelegationRepository.saveAndFlush(any(ApprovalDelegation.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        CreateApprovalDelegationRequest request =
                new CreateApprovalDelegationRequest(delegatorId, delegateId, effectiveFrom, effectiveTo);

        ApprovalDelegationResponse response = approvalDelegationService.create(request);

        assertThat(response.delegatorId()).isEqualTo(delegatorId);
        assertThat(response.delegateId()).isEqualTo(delegateId);
        assertThat(response.effectiveFrom()).isEqualTo(effectiveFrom);
        assertThat(response.effectiveTo()).isEqualTo(effectiveTo);
        assertThat(response.deletedAt()).isNull();
        verify(approvalDelegationRepository).saveAndFlush(any(ApprovalDelegation.class));
    }

    @Test
    void isActiveDelegateReflectsRepositoryDateQuery() {
        LocalDate onDate = effectiveFrom;
        when(approvalDelegationRepository.findActiveDelegations(delegatorId, delegateId, onDate))
                .thenReturn(List.of(new ApprovalDelegation(delegatorId, delegateId, effectiveFrom, effectiveTo)));

        assertThat(approvalDelegationService.isActiveDelegate(delegatorId, delegateId, onDate)).isTrue();
    }

    @Test
    void isActiveDelegateReturnsFalseWhenNoActiveDelegation() {
        LocalDate onDate = effectiveTo.plusDays(1);
        when(approvalDelegationRepository.findActiveDelegations(delegatorId, delegateId, onDate))
                .thenReturn(List.of());

        assertThat(approvalDelegationService.isActiveDelegate(delegatorId, delegateId, onDate)).isFalse();
    }

    @Test
    void revokeSoftDeletesDelegation() {
        UUID id = UUID.randomUUID();
        ApprovalDelegation delegation = new ApprovalDelegation(delegatorId, delegateId, effectiveFrom, effectiveTo);
        when(approvalDelegationRepository.findById(id)).thenReturn(Optional.of(delegation));

        approvalDelegationService.revoke(id);

        assertThat(delegation.getDeletedAt()).isNotNull();
        verify(approvalDelegationRepository).saveAndFlush(delegation);
    }

    @Test
    void revokeUnknownDelegationThrowsNotFound() {
        UUID id = UUID.randomUUID();
        when(approvalDelegationRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> approvalDelegationService.revoke(id))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
