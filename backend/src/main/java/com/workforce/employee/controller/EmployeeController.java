package com.workforce.employee.controller;

import com.workforce.common.dto.ApiResponse;
import com.workforce.common.dto.PageResponse;
import com.workforce.common.enums.EmploymentStatus;
import com.workforce.common.exception.BusinessException;

import com.workforce.employee.dto.*;
import com.workforce.employee.service.EmployeeService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Set;

@RestController
@RequestMapping("/api/v1/employees")
@RequiredArgsConstructor
public class EmployeeController {

    private final EmployeeService employeeService;

    private static final Set<String> ALLOWED_SORT_FIELDS =
            Set.of(
                    "id",
                    "employeeId",
                    "firstName",
                    "lastName",
                    "email",
                    "dateOfJoining",
                    "employmentStatus",
                    "createdAt",
                    "updatedAt"
            );

    @PostMapping
    public ResponseEntity<ApiResponse<EmployeeResponse>> create(
            @Valid @RequestBody EmployeeCreateRequest request
    ) {

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(ApiResponse.success(
                        "Employee created successfully",
                        employeeService.create(request)
                ));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<EmployeeResponse>> update(
            @PathVariable Long id,
            @Valid @RequestBody EmployeeUpdateRequest request
    ) {

        return ResponseEntity.ok(
                ApiResponse.success(
                        "Employee updated successfully",
                        employeeService.update(id, request)
                )
        );
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<EmployeeResponse>> getById(
            @PathVariable Long id
    ) {

        return ResponseEntity.ok(
                ApiResponse.success(
                        "Employee retrieved successfully",
                        employeeService.getById(id)
                )
        );
    }

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<EmployeeResponse>>>
    getAll(

            @RequestParam(defaultValue = "")
            String search,

            @RequestParam(required = false)
            Long departmentId,

            @RequestParam(required = false)
            EmploymentStatus status,

            @RequestParam(defaultValue = "0")
            int page,

            @RequestParam(defaultValue = "10")
            int size,

            @RequestParam(defaultValue = "firstName")
            String sortBy,

            @RequestParam(defaultValue = "asc")
            String direction
    ) {

        if (page < 0 || size < 1 || size > 100) {
            throw new BusinessException(
                    "Invalid pagination parameters"
            );
        }

        if (!ALLOWED_SORT_FIELDS.contains(sortBy)) {
            throw new BusinessException(
                    "Invalid sort field"
            );
        }

        if (!direction.equalsIgnoreCase("asc")
                && !direction.equalsIgnoreCase("desc")) {

            throw new BusinessException(
                    "Invalid sort direction"
            );
        }

        Sort sort = Sort.by(
                Sort.Direction.fromString(direction),
                sortBy
        );

        if (!sortBy.equals("id")) {
            sort = sort.and(Sort.by("id"));
        }

        PageRequest pageable = PageRequest.of(
                page, size, sort
        );

        return ResponseEntity.ok(
                ApiResponse.success(
                        "Employees retrieved successfully",
                        employeeService.getAll(
                                search,
                                departmentId,
                                status,
                                pageable
                        )
                )
        );
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deactivate(
            @PathVariable Long id
    ) {

        employeeService.deactivate(id);

        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<EmployeeResponse>>
    getMyProfile() {

        return ResponseEntity.ok(
                ApiResponse.success(
                        "Profile retrieved successfully",
                        employeeService.getMyProfile()
                )
        );
    }

    @PatchMapping("/me")
    public ResponseEntity<ApiResponse<EmployeeResponse>>
    updateMyProfile(
            @Valid @RequestBody SelfServiceUpdateRequest request
    ) {

        return ResponseEntity.ok(
                ApiResponse.success(
                        "Profile updated successfully",
                        employeeService.updateMyProfile(request)
                )
        );
    }
}