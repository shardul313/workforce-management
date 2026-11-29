package com.workforce.dashboard.service;

import com.workforce.bulkimport.repository.ImportRepository;
import com.workforce.common.enums.LeaveStatus;
import com.workforce.common.exception.ResourceNotFoundException;
import com.workforce.common.util.SecurityUtils;
import com.workforce.dashboard.dto.DashboardModels.*;
import com.workforce.dashboard.repository.DashboardRepository;
import com.workforce.employee.repository.EmployeeRepository;
import com.workforce.leave.repository.LeaveRepository;
import com.workforce.workflow.repository.WorkflowRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

@Service
@RequiredArgsConstructor
public class DashboardService {
    private static final PageRequest RECENT = PageRequest.of(0, 5);
    private static final PageRequest PREVIEW = PageRequest.of(0, 3);

    private final DashboardRepository dashboard;
    private final EmployeeRepository employees;
    private final LeaveRepository leave;
    private final ImportRepository imports;
    private final WorkflowRepository workflows;

    @PreAuthorize("isAuthenticated()")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Dashboard overview() {
        Long employeeId = SecurityUtils.getCurrentEmployeeId();
        boolean hr = SecurityUtils.isHrAdmin();
        boolean manager = SecurityUtils.isManager();
        LocalDate date = LocalDate.now();
        Profile profile = dashboard.profile(employeeId)
                .orElseThrow(() -> new ResourceNotFoundException("Employee profile not found"));
        var balances = leave.balances(employeeId, date.getYear());
        var recent = leave.list(employeeId, false, false, null, RECENT).stream()
                .map(item -> new LeaveItem(item.id(), item.leaveTypeName(), item.startDate(), item.endDate(),
                        item.workingDays(), item.status(), item.currentStepName()))
                .toList();

        if (hr) {
            return new Dashboard(Scope.ORGANIZATION, date, profile, dashboard.organization(), null,
                    approvalQueue(employeeId, true), adminActivity(), balances, recent);
        }
        if (manager) {
            return new Dashboard(Scope.TEAM, date, profile, null,
                    dashboard.team(employeeId, employees.findAllReportIds(employeeId), date),
                    approvalQueue(employeeId, false), null, balances, recent);
        }
        return new Dashboard(Scope.PERSONAL, date, profile, null, null, null, null, balances, recent);
    }

    private ApprovalQueue approvalQueue(Long employeeId, boolean hr) {
        var page = leave.list(employeeId, true, hr, LeaveStatus.PENDING, PREVIEW);
        var previews = page.stream().map(item -> new ApprovalItem(item.id(), item.employeeName(), item.leaveTypeName(),
                item.startDate(), item.endDate(), item.currentStepName())).toList();
        return new ApprovalQueue(page.getTotalElements(), previews);
    }

    private AdminActivity adminActivity() {
        WorkflowSummary workflow = workflows.active()
                .map(item -> new WorkflowSummary(item.name(), item.version())).orElse(null);
        var jobs = imports.list(SecurityUtils.getCurrentUserId(), PREVIEW).stream()
                .map(job -> new ImportItem(job.id(), job.originalFilename(), job.status(), job.totalRows(),
                        job.processedRows(), job.failedRows(), job.createdAt())).toList();
        return new AdminActivity(workflow, jobs);
    }
}