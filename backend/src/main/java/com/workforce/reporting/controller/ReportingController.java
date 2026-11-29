package com.workforce.reporting.controller;

import com.workforce.common.dto.ApiResponse;
import com.workforce.reporting.dto.*;
import com.workforce.reporting.service.ReportingService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/reporting")
@RequiredArgsConstructor
public class ReportingController {

    private final ReportingService reportingService;

    @GetMapping("/employees/{id}/direct-reports")
    public ResponseEntity<
            ApiResponse<List<ReportingEmployeeResponse>>>
    getDirectReports(@PathVariable Long id) {

        return ResponseEntity.ok(
                ApiResponse.success(
                        "Direct reports retrieved successfully",
                        reportingService.getDirectReports(id)
                )
        );
    }

    @GetMapping("/employees/{id}/indirect-reports")
    public ResponseEntity<
            ApiResponse<List<ReportingEmployeeResponse>>>
    getIndirectReports(@PathVariable Long id) {

        return ResponseEntity.ok(
                ApiResponse.success(
                        "Indirect reports retrieved successfully",
                        reportingService.getIndirectReports(id)
                )
        );
    }

    @GetMapping("/employees/{id}/all-reports")
    public ResponseEntity<
            ApiResponse<List<ReportingEmployeeResponse>>>
    getAllReports(@PathVariable Long id) {

        return ResponseEntity.ok(
                ApiResponse.success(
                        "All reports retrieved successfully",
                        reportingService.getAllReports(id)
                )
        );
    }

    @GetMapping("/employees/{id}/chain")
    public ResponseEntity<
            ApiResponse<List<ReportingEmployeeResponse>>>
    getReportingChain(@PathVariable Long id) {

        return ResponseEntity.ok(
                ApiResponse.success(
                        "Reporting chain retrieved successfully",
                        reportingService.getReportingChain(id)
                )
        );
    }

    @GetMapping("/employees/{id}/tree")
    public ResponseEntity<ApiResponse<ReportingTreeResponse>>
    getEmployeeTree(@PathVariable Long id) {

        return ResponseEntity.ok(
                ApiResponse.success(
                        "Employee hierarchy retrieved successfully",
                        reportingService.getEmployeeTree(id)
                )
        );
    }

    @GetMapping("/organization-tree")
    public ResponseEntity<
            ApiResponse<List<ReportingTreeResponse>>>
    getOrganizationTree() {

        return ResponseEntity.ok(
                ApiResponse.success(
                        "Organization tree retrieved successfully",
                        reportingService.getOrganizationTree()
                )
        );
    }

    @GetMapping("/my-team")
    public ResponseEntity<ApiResponse<ReportingTreeResponse>>
    getMyTeam() {

        return ResponseEntity.ok(
                ApiResponse.success(
                        "Team hierarchy retrieved successfully",
                        reportingService.getMyTeam()
                )
        );
    }

    @GetMapping("/my-chain")
    public ResponseEntity<
            ApiResponse<List<ReportingEmployeeResponse>>>
    getMyReportingChain() {

        return ResponseEntity.ok(
                ApiResponse.success(
                        "Reporting chain retrieved successfully",
                        reportingService.getMyReportingChain()
                )
        );
    }

    @GetMapping("/eligible-managers/{id}")
    public ResponseEntity<
            ApiResponse<List<ReportingEmployeeResponse>>>
    getEligibleManagers(@PathVariable Long id) {

        return ResponseEntity.ok(
                ApiResponse.success(
                        "Eligible managers retrieved successfully",
                        reportingService.getEligibleManagers(id)
                )
        );
    }

    @PatchMapping("/employees/{id}/manager")
    public ResponseEntity<ApiResponse<ReportingEmployeeResponse>>
    assignManager(
            @PathVariable Long id,
            @Valid @RequestBody ManagerAssignmentRequest request
    ) {

        return ResponseEntity.ok(
                ApiResponse.success(
                        "Reporting manager updated successfully",
                        reportingService.assignManager(id, request)
                )
        );
    }
}