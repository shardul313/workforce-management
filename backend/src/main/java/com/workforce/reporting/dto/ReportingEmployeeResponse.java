package com.workforce.reporting.dto;

import com.workforce.common.enums.EmploymentStatus;

public record ReportingEmployeeResponse(

        Long id,
        String employeeId,
        String firstName,
        String lastName,
        Long departmentId,
        String departmentName,
        String positionTitle,
        Long managerId,
        EmploymentStatus employmentStatus,
        Long version,
        Integer level

) {}