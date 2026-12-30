package com.example.expense.repository;

import com.example.expense.entity.ExpenseItem;
import com.example.expense.entity.ExpenseStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.UUID;

public interface ExpenseItemRepository extends JpaRepository<ExpenseItem, UUID> {

    @Query("""
            select sum(i.amount) from ExpenseItem i
            where i.report.employeeId in (
                select e.id from Employee e
                where lower(trim(both from e.department)) = lower(trim(both from :department))
            )
            and i.report.status in :statuses
            and i.expenseDate >= :periodStart
            and i.expenseDate <= :periodEnd
            """)
    BigDecimal sumCommittedSpendByDepartmentAndPeriod(@Param("department") String department,
                                                      @Param("statuses") Collection<ExpenseStatus> statuses,
                                                      @Param("periodStart") LocalDate periodStart,
                                                      @Param("periodEnd") LocalDate periodEnd);
}
