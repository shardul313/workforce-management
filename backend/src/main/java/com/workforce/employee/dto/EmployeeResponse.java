package com.workforce.employee.dto;

import com.workforce.common.enums.EmploymentStatus;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.time.LocalDate;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record EmployeeResponse(

        Long id,
        String employeeId,
        String firstName,
        String lastName,
        String email,
        String phoneNumber,
        String address,
        LocalDate dateOfJoining,

        Long departmentId,
        String departmentName,

        Long positionId,
        String positionTitle,

        Long managerId,
        String managerName,

        EmploymentStatus employmentStatus,
        Long version,
        Instant createdAt,
        Instant updatedAt
) {}