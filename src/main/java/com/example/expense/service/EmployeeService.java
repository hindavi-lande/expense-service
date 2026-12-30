package com.example.expense.service;

import com.example.expense.dto.EmployeeRequest;
import com.example.expense.dto.EmployeeResponse;
import com.example.expense.entity.Employee;
import com.example.expense.exception.DuplicateEmployeeException;
import com.example.expense.exception.ResourceNotFoundException;
import com.example.expense.repository.EmployeeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class EmployeeService {

    private final EmployeeRepository employeeRepository;

    public EmployeeService(EmployeeRepository employeeRepository) {
        this.employeeRepository = employeeRepository;
    }

    @Transactional
    public EmployeeResponse create(EmployeeRequest request) {
        if (employeeRepository.existsByEmployeeCode(request.employeeCode())) {
            throw new DuplicateEmployeeException(
                    "An employee with code '" + request.employeeCode() + "' already exists");
        }
        if (employeeRepository.existsByEmail(request.email())) {
            throw new DuplicateEmployeeException(
                    "An employee with email '" + request.email() + "' already exists");
        }
        Employee employee = new Employee(
                request.employeeCode(),
                request.fullName(),
                request.email(),
                request.department()
        );
        return EmployeeResponse.from(employeeRepository.saveAndFlush(employee));
    }

    @Transactional(readOnly = true)
    public List<EmployeeResponse> findAll() {
        return employeeRepository.findAll().stream()
                .map(EmployeeResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public EmployeeResponse findById(UUID id) {
        Employee employee = employeeRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", id));
        return EmployeeResponse.from(employee);
    }
}
