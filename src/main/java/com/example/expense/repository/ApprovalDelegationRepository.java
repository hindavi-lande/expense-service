package com.example.expense.repository;

import com.example.expense.entity.ApprovalDelegation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface ApprovalDelegationRepository extends JpaRepository<ApprovalDelegation, UUID> {

    @Query("""
            select d from ApprovalDelegation d
            where d.deletedAt is null
              and d.delegatorId = :delegatorId
              and d.delegateId = :delegateId
              and d.effectiveFrom <= :onDate
              and d.effectiveTo >= :onDate
            """)
    List<ApprovalDelegation> findActiveDelegations(@Param("delegatorId") UUID delegatorId,
                                                   @Param("delegateId") UUID delegateId,
                                                   @Param("onDate") LocalDate onDate);

    @Query("""
            select d from ApprovalDelegation d
            where d.deletedAt is null
              and d.delegatorId = :delegatorId
              and d.effectiveFrom <= :effectiveTo
              and d.effectiveTo >= :effectiveFrom
            """)
    List<ApprovalDelegation> findActiveOverlapping(@Param("delegatorId") UUID delegatorId,
                                                   @Param("effectiveFrom") LocalDate effectiveFrom,
                                                   @Param("effectiveTo") LocalDate effectiveTo);

    @Query("""
            select d from ApprovalDelegation d
            where d.deletedAt is null
              and (:delegatorId is null or d.delegatorId = :delegatorId)
              and (:delegateId is null or d.delegateId = :delegateId)
              and (:effectiveOn is null
                   or (d.effectiveFrom <= :effectiveOn and d.effectiveTo >= :effectiveOn))
            order by d.effectiveFrom desc, d.createdAt desc
            """)
    List<ApprovalDelegation> search(@Param("delegatorId") UUID delegatorId,
                                    @Param("delegateId") UUID delegateId,
                                    @Param("effectiveOn") LocalDate effectiveOn);
}
