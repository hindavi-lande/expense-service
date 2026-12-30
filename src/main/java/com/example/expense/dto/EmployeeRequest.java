package com.example.expense.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record EmployeeRequest(
        @NotBlank @Size(max = 32)
        @Pattern(regexp = "^[A-Z0-9-]+$", message = "must contain only uppercase letters, digits and hyphens")
        String employeeCode,

        @NotBlank @Size(max = 120)
        String fullName,

        @NotBlank @Email @Size(max = 150)
        String email,

        @Size(max = 100)
        String department
) {
}
