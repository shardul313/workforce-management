package com.workforce.reporting.dto;

import com.workforce.common.enums.EmploymentStatus;

import java.util.List;

public record ReportingTreeResponse(

        Long id,
        String employeeId,
        String firstName,
        String lastName,
        Long departmentId,
        String departmentName,
        String positionTitle,
        EmploymentStatus employmentStatus,
        Long version,
        Integer level,
        List<ReportingTreeResponse> children

) {}