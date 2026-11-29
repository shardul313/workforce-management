package com.workforce.department.service;

import com.workforce.common.dto.PageResponse;
import com.workforce.department.dto.*;

import org.springframework.data.domain.Pageable;

import java.util.List;

public interface DepartmentService {

    DepartmentResponse create(
            DepartmentCreateRequest request
    );

    DepartmentResponse update(
            Long id,
            DepartmentUpdateRequest request
    );

    DepartmentResponse getById(Long id);

    PageResponse<DepartmentResponse> getAll(
            String search,
            Boolean active,
            Pageable pageable
    );

    void deactivate(Long id);

    DepartmentResponse activate(Long id);

    List<DepartmentTreeResponse> getTree();
}