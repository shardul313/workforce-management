package com.workforce.dashboard.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.workforce.common.enums.ImportStatus;
import com.workforce.common.enums.LeaveStatus;
import com.workforce.leave.dto.LeaveModels.Balance;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class DashboardModels {
    private DashboardModels() {}

    public enum Scope { ORGANIZATION, TEAM, PERSONAL }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Dashboard(
            Scope scope, LocalDate date, Profile profile, Organization organization, Team team,
            ApprovalQueue approvals, AdminActivity adminActivity, List<Balance> balances, List<LeaveItem> recentLeave
    ) {}

    public record Profile(String employeeName, String departmentName, String positionTitle) {}

    public record Organization(
            long activeEmployees, long activeDepartments, long filledPositions, long vacantPositions,
            List<DepartmentHeadcount> departmentHeadcount
    ) {}

    public record DepartmentHeadcount(Long departmentId, String name, long activeEmployees) {}

    public record Team(long activeReports, long directReports, long onLeaveToday) {}

    public record ApprovalQueue(long pendingCount, List<ApprovalItem> recent) {}

    public record ApprovalItem(Long id, String employeeName, String leaveTypeName,
            LocalDate startDate, LocalDate endDate, String currentStepName) {}

    public record LeaveItem(Long id, String leaveTypeName, LocalDate startDate, LocalDate endDate,
            int workingDays, LeaveStatus status, String currentStepName) {}

    public record AdminActivity(WorkflowSummary activeWorkflow, List<ImportItem> recentImports) {}

    public record WorkflowSummary(String name, int version) {}

    public record ImportItem(Long id, String filename, ImportStatus status, int totalRows,
            int processedRows, int failedRows, Instant createdAt) {}
}