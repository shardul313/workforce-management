package com.workforce.employee.service;

import com.workforce.common.dto.PageResponse;
import com.workforce.common.enums.EmploymentStatus;
import com.workforce.employee.dto.*;

import org.springframework.data.domain.Pageable;

public interface EmployeeService {

    EmployeeResponse create(
            EmployeeCreateRequest request
    );

    EmployeeResponse update(
            Long id,
            EmployeeUpdateRequest request
    );

    EmployeeResponse getById(Long id);

    PageResponse<EmployeeResponse> getAll(
            String search,
            Long departmentId,
            EmploymentStatus status,
            Pageable pageable
    );

    void deactivate(Long id);

    EmployeeResponse getMyProfile();

    EmployeeResponse updateMyProfile(
            SelfServiceUpdateRequest request
    );
}