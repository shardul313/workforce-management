package com.workforce.department.mapper;

import com.workforce.department.dto.DepartmentResponse;
import com.workforce.department.entity.Department;

import org.springframework.stereotype.Component;

@Component
public class DepartmentMapper {

    public DepartmentResponse toResponse(
            Department department
    ) {

        Department parent =
                department.getParentDepartment();

        return new DepartmentResponse(
                department.getId(),
                department.getDepartmentCode(),
                department.getDepartmentName(),
                department.getDescription(),
                parent == null ? null : parent.getId(),
                parent == null
                        ? null
                        : parent.getDepartmentName(),
                department.isActive(),
                department.getCreatedAt(),
                department.getUpdatedAt()
        );
    }
}