package com.workforce.workflow.controller;

import com.workforce.common.dto.ApiResponse;
import com.workforce.common.dto.PageResponse;
import com.workforce.common.exception.BusinessException;
import com.workforce.workflow.dto.WorkflowModels.*;
import com.workforce.workflow.service.WorkflowService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/workflows")
@RequiredArgsConstructor
public class WorkflowController {
    private final WorkflowService workflows;

    @GetMapping
    public ApiResponse<PageResponse<Version>> list(
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new BusinessException("Invalid pagination parameters");
        }
        return ApiResponse.success("Workflow versions retrieved", workflows.list(PageRequest.of(page, size)));
    }

    @GetMapping("/active")
    public ApiResponse<Detail> active() {
        return ApiResponse.success("Active workflow retrieved", workflows.active());
    }

    @GetMapping("/{id}")
    public ApiResponse<Detail> get(@PathVariable Long id) {
        return ApiResponse.success("Workflow version retrieved", workflows.get(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<Detail> create(@Valid @RequestBody CreateVersion request) {
        return ApiResponse.success("Workflow version created", workflows.create(request));
    }

    @PatchMapping("/{id}/activate")
    public ApiResponse<Detail> activate(@PathVariable Long id, @Valid @RequestBody ActivateVersion request) {
        return ApiResponse.success("Workflow version activated", workflows.activate(id, request));
    }
}