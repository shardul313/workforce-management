package com.workforce.department.dto;

import jakarta.validation.constraints.*;

public record DepartmentUpdateRequest(

        @NotBlank
        @Size(max = 150)
        String departmentName,

        @Size(max = 2000)
        String description,

        @Positive
        Long parentDepartmentId

) {
}