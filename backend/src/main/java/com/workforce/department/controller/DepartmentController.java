package com.workforce.department.controller;

import com.workforce.common.dto.*;
import com.workforce.common.exception.BusinessException;
import com.workforce.department.dto.*;
import com.workforce.department.service.DepartmentService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/departments")
@RequiredArgsConstructor
public class DepartmentController {

    private final DepartmentService service;

    @PostMapping
    public ResponseEntity<ApiResponse<DepartmentResponse>>
            create(
                @Valid
                @RequestBody DepartmentCreateRequest request
            ) {

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(ApiResponse.success(
                        "Department created successfully",
                        service.create(request)
                ));
    }

    @PutMapping("/{id}")
    public ApiResponse<DepartmentResponse> update(
            @PathVariable Long id,
            @Valid
            @RequestBody DepartmentUpdateRequest request
    ) {

        return ApiResponse.success(
                "Department updated successfully",
                service.update(id, request)
        );
    }

    @GetMapping("/{id}")
    public ApiResponse<DepartmentResponse> getById(
            @PathVariable Long id
    ) {

        return ApiResponse.success(
                "Department retrieved successfully",
                service.getById(id)
        );
    }

    @GetMapping
    public ApiResponse<PageResponse<DepartmentResponse>>
            getAll(

                @RequestParam(defaultValue = "")
                String search,

                @RequestParam(required = false)
                Boolean active,

                @RequestParam(defaultValue = "0")
                int page,

                @RequestParam(defaultValue = "10")
                int size,

                @RequestParam(defaultValue = "departmentName")
                String sortBy,

                @RequestParam(defaultValue = "asc")
                String direction
            ) {

        Set<String> allowedFields = Set.of(
                "id",
                "departmentCode",
                "departmentName",
                "createdAt",
                "updatedAt"
        );

        if (!allowedFields.contains(sortBy)) {

            throw new BusinessException(
                "Invalid sorting field"
            );
        }

        if (page < 0 || size < 1 || size > 100) {

            throw new BusinessException(
                "Invalid pagination parameters"
            );
        }

        if (!"asc".equalsIgnoreCase(direction)
                && !"desc".equalsIgnoreCase(direction)) {

            throw new BusinessException(
                "Invalid sorting direction"
            );
        }

        Sort sort = Sort.by(
                Sort.Direction.fromString(direction),
                sortBy
        );

        if (!"id".equals(sortBy)) {
            sort = sort.and(Sort.by("id"));
        }

        Pageable pageable = PageRequest.of(
                page,
                size,
                sort
        );

        return ApiResponse.success(
                "Departments retrieved successfully",
                service.getAll(search, active, pageable)
        );
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deactivate(
            @PathVariable Long id
    ) {

        service.deactivate(id);

        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/activate")
    public ApiResponse<DepartmentResponse> activate(
            @PathVariable Long id
    ) {

        return ApiResponse.success(
                "Department activated successfully",
                service.activate(id)
        );
    }

    @GetMapping("/tree")
    public ApiResponse<List<DepartmentTreeResponse>>
            getTree() {

        return ApiResponse.success(
                "Department hierarchy retrieved",
                service.getTree()
        );
    }
}