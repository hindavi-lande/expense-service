package com.example.expense.repository;

import com.example.expense.entity.Employee;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface EmployeeRepository extends JpaRepository<Employee, UUID> {

    boolean existsByEmployeeCode(String employeeCode);

    boolean existsByEmail(String email);

    @Query("""
            select e.id from Employee e
            where lower(trim(both from e.department)) = lower(trim(both from :department))
            """)
    List<UUID> findIdsByDepartment(@Param("department") String department);
}
