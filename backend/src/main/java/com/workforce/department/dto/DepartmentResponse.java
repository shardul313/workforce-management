package com.workforce.department.dto;

import java.time.Instant;

public record DepartmentResponse(

        Long id,
        String departmentCode,
        String departmentName,
        String description,
        Long parentDepartmentId,
        String parentDepartmentName,
        boolean active,
        Instant createdAt,
        Instant updatedAt

) {
}