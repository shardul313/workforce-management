package com.workforce.department.dto;

import java.util.List;

public record DepartmentTreeResponse(

        Long id,
        String departmentCode,
        String departmentName,
        boolean active,
        List<DepartmentTreeResponse> children

) {
}