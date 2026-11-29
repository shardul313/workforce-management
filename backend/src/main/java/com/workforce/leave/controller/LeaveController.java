package com.workforce.leave.controller;

import com.workforce.common.dto.ApiResponse;
import com.workforce.common.dto.PageResponse;
import com.workforce.common.enums.LeaveStatus;
import com.workforce.common.exception.BusinessException;
import com.workforce.leave.dto.LeaveModels.*;
import com.workforce.leave.service.LeaveService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/leave")
@RequiredArgsConstructor
public class LeaveController {
    private final LeaveService service;

    @GetMapping("/balances")
    public ApiResponse<List<Balance>> balances(@RequestParam(required = false) Integer year) {
        return ApiResponse.success("Leave balances retrieved", service.balances(year == null ? LocalDate.now().getYear() : year));
    }

    @GetMapping("/employees/{employeeId}/balances")
    public ApiResponse<List<Balance>> employeeBalances(@PathVariable Long employeeId, @RequestParam int year) {
        return ApiResponse.success("Leave balances retrieved", service.employeeBalances(employeeId, year));
    }

    @PutMapping("/employees/{employeeId}/balances/{typeId}")
    public ApiResponse<List<Balance>> allocate(@PathVariable Long employeeId, @PathVariable Long typeId,
            @RequestParam int year, @Valid @RequestBody Allocation request) {
        return ApiResponse.success("Leave allocation updated", service.allocate(employeeId, typeId, year, request.allocatedDays()));
    }

    @PostMapping("/requests")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<Detail> submit(@Valid @RequestBody Submission request) {
        return ApiResponse.success("Leave request submitted", service.submit(request));
    }

    @GetMapping("/requests")
    public ApiResponse<PageResponse<Request>> requests(@RequestParam(required = false) LeaveStatus status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.success("Leave requests retrieved", service.requests(status, page(page, size)));
    }

    @GetMapping("/overview")
    public ApiResponse<PageResponse<OverviewItem>> overview(
            @RequestParam(required = false) LeaveStatus status,
            @RequestParam(defaultValue = "") String search,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.success("Leave overview retrieved", service.overview(status, search, page(page, size)));
    }

    @GetMapping("/inbox")
    public ApiResponse<PageResponse<Request>> inbox(
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.success("Approval inbox retrieved", service.inbox(page(page, size)));
    }

    @GetMapping("/requests/{id}")
    public ApiResponse<Detail> get(@PathVariable Long id) {
        return ApiResponse.success("Leave request retrieved", service.get(id));
    }

    @PostMapping("/requests/{id}/decision")
    public ApiResponse<Detail> decide(@PathVariable Long id, @Valid @RequestBody Decision decision) {
        return ApiResponse.success("Approval decision recorded", service.decide(id, decision));
    }

    private PageRequest page(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new BusinessException("Invalid pagination parameters");
        }
        return PageRequest.of(page, size);
    }
}