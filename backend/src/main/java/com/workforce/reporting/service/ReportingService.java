package com.workforce.reporting.service;

import com.workforce.reporting.dto.*;

import java.util.List;

public interface ReportingService {

    List<ReportingEmployeeResponse> getDirectReports(
            Long employeeId
    );

    List<ReportingEmployeeResponse> getIndirectReports(
            Long employeeId
    );

    List<ReportingEmployeeResponse> getAllReports(
            Long employeeId
    );

    List<ReportingEmployeeResponse> getReportingChain(
            Long employeeId
    );

    ReportingTreeResponse getEmployeeTree(
            Long employeeId
    );

    List<ReportingTreeResponse> getOrganizationTree();

    ReportingTreeResponse getMyTeam();

    List<ReportingEmployeeResponse> getMyReportingChain();

    List<ReportingEmployeeResponse> getEligibleManagers(
            Long employeeId
    );

    ReportingEmployeeResponse assignManager(
            Long employeeId,
            ManagerAssignmentRequest request
    );
}