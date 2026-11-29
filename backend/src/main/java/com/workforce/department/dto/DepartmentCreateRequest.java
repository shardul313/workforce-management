package com.workforce.department.dto;

import jakarta.validation.constraints.*;

public record DepartmentCreateRequest(

        @NotBlank
        @Size(max = 30)
        @Pattern(regexp = "[A-Za-z0-9_-]+")
        String departmentCode,

        @NotBlank
        @Size(max = 150)
        String departmentName,

        @Size(max = 2000)
        String description,

        @Positive
        Long parentDepartmentId

) {
}