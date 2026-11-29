package com.workforce.position.controller;

import com.workforce.common.dto.ApiResponse;
import com.workforce.common.dto.PageResponse;
import com.workforce.common.exception.BusinessException;
import com.workforce.position.dto.*;
import com.workforce.position.service.PositionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/positions")
@RequiredArgsConstructor
public class PositionController {
    private static final Set<String> SORT_FIELDS = Set.of("id", "positionCode", "title", "createdAt", "updatedAt");
    private final PositionService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<PositionResponse> create(@Valid @RequestBody PositionCreateRequest request) {
        return ApiResponse.success("Position created", service.create(request));
    }

    @PutMapping("/{id}")
    public ApiResponse<PositionResponse> update(@PathVariable Long id, @Valid @RequestBody PositionUpdateRequest request) {
        return ApiResponse.success("Position updated", service.update(id, request));
    }

    @GetMapping("/{id}")
    public ApiResponse<PositionResponse> get(@PathVariable Long id) {
        return ApiResponse.success("Position retrieved", service.get(id));
    }

    @GetMapping
    public ApiResponse<PageResponse<PositionResponse>> search(
            @RequestParam(defaultValue = "") String search, @RequestParam(required = false) Long departmentId,
            @RequestParam(required = false) Boolean active, @RequestParam(required = false) Boolean vacant,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "positionCode") String sortBy, @RequestParam(defaultValue = "asc") String direction) {
        return ApiResponse.success("Positions retrieved",
                service.search(search, departmentId, active, vacant, pageable(page, size, sortBy, direction)));
    }

    @GetMapping("/vacant")
    public ApiResponse<PageResponse<PositionResponse>> vacancies(
            @RequestParam(required = false) Long departmentId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "positionCode") String sortBy, @RequestParam(defaultValue = "asc") String direction) {
        return ApiResponse.success("Vacant positions retrieved", service.vacancies(departmentId, pageable(page, size, sortBy, direction)));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivate(@PathVariable Long id) {
        service.setActive(id, false);
    }

    @PatchMapping("/{id}/activate")
    public ApiResponse<PositionResponse> activate(@PathVariable Long id) {
        return ApiResponse.success("Position activated", service.setActive(id, true));
    }

    @PostMapping("/{id}/assign")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<PositionAssignmentResponse> assign(
            @PathVariable Long id, @Valid @RequestBody PositionAssignmentRequest request) {
        return ApiResponse.success("Position assigned", service.assign(id, request));
    }

    @PatchMapping("/{id}/end-assignment")
    public ApiResponse<PositionAssignmentResponse> end(
            @PathVariable Long id, @Valid @RequestBody EndAssignmentRequest request) {
        return ApiResponse.success("Assignment ended", service.end(id, request));
    }

    @GetMapping("/{id}/history")
    public ApiResponse<List<PositionAssignmentResponse>> positionHistory(@PathVariable Long id) {
        return ApiResponse.success("Position history retrieved", service.positionHistory(id));
    }

    @GetMapping("/employees/{id}/history")
    public ApiResponse<List<PositionAssignmentResponse>> employeeHistory(@PathVariable Long id) {
        return ApiResponse.success("Employee history retrieved", service.employeeHistory(id));
    }

    @GetMapping("/employees/{id}/current")
    public ApiResponse<PositionAssignmentResponse> current(@PathVariable Long id) {
        return ApiResponse.success("Current assignment retrieved", service.current(id));
    }

    private Pageable pageable(int page, int size, String sortBy, String direction) {
        if (page < 0 || size < 1 || size > 100 || !SORT_FIELDS.contains(sortBy)) {
            throw new BusinessException("Invalid pagination or sorting field");
        }
        var sortDirection = Sort.Direction.fromOptionalString(direction)
                .orElseThrow(() -> new BusinessException("Invalid sorting direction"));
        return PageRequest.of(page, size, Sort.by(sortDirection, sortBy));
    }
}