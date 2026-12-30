package com.example.expense.repository;

import com.example.expense.entity.DepartmentBudget;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DepartmentBudgetRepository extends JpaRepository<DepartmentBudget, UUID> {

    List<DepartmentBudget> findByDeletedAtIsNullOrderByPeriodStartDesc();

    Optional<DepartmentBudget> findByIdAndDeletedAtIsNull(UUID id);

    @Query("""
            select b from DepartmentBudget b
            where b.deletedAt is null
            and lower(trim(both from b.department)) = lower(trim(both from :department))
            and b.periodStart <= :date
            and b.periodEnd >= :date
            """)
    Optional<DepartmentBudget> findCoveringActiveBudget(@Param("department") String department,
                                                        @Param("date") LocalDate date);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select b from DepartmentBudget b
            where b.deletedAt is null
            and lower(trim(both from b.department)) = lower(trim(both from :department))
            and b.periodStart <= :date
            and b.periodEnd >= :date
            """)
    Optional<DepartmentBudget> findCoveringActiveBudgetForUpdate(@Param("department") String department,
                                                                 @Param("date") LocalDate date);

    @Query("""
            select count(b) from DepartmentBudget b
            where b.deletedAt is null
            and lower(trim(both from b.department)) = lower(trim(both from :department))
            and b.periodStart <= :periodEnd
            and b.periodEnd >= :periodStart
            """)
    long countActiveOverlapping(@Param("department") String department,
                                @Param("periodStart") LocalDate periodStart,
                                @Param("periodEnd") LocalDate periodEnd);

    @Query("""
            select count(b) from DepartmentBudget b
            where b.deletedAt is null
            and b.id <> :excludeId
            and lower(trim(both from b.department)) = lower(trim(both from :department))
            and b.periodStart <= :periodEnd
            and b.periodEnd >= :periodStart
            """)
    long countActiveOverlappingExcluding(@Param("department") String department,
                                         @Param("periodStart") LocalDate periodStart,
                                         @Param("periodEnd") LocalDate periodEnd,
                                         @Param("excludeId") UUID excludeId);

    default boolean existsActiveOverlapping(String department, LocalDate periodStart, LocalDate periodEnd) {
        return countActiveOverlapping(department, periodStart, periodEnd) > 0;
    }

    default boolean existsActiveOverlappingExcluding(String department, LocalDate periodStart,
                                                     LocalDate periodEnd, UUID excludeId) {
        return countActiveOverlappingExcluding(department, periodStart, periodEnd, excludeId) > 0;
    }
}
