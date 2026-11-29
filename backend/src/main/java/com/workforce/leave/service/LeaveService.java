package com.workforce.leave.service;

import com.workforce.common.dto.PageResponse;
import com.workforce.common.enums.EmploymentStatus;
import com.workforce.common.enums.LeaveStatus;
import com.workforce.common.exception.*;
import com.workforce.common.util.SecurityUtils;
import com.workforce.employee.repository.EmployeeRepository;
import com.workforce.leave.dto.LeaveModels.*;
import com.workforce.leave.repository.LeaveRepository;
import com.workforce.reporting.repository.ReportingRepository;
import com.workforce.workflow.service.LeaveApprovalEngine;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.util.List;

@Service
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class LeaveService {
    private final LeaveRepository leave;
    private final EmployeeRepository employees;
    private final ReportingRepository reporting;
    private final LeaveApprovalEngine approvals;

    public List<Balance> balances(int year) {
        validateYear(year);
        return leave.balances(SecurityUtils.getCurrentEmployeeId(), year);
    }

    @PreAuthorize("hasRole('HR_ADMIN')")
    public List<Balance> employeeBalances(Long employeeId, int year) {
        validateYear(year);
        findEmployee(employeeId);
        return leave.balances(employeeId, year);
    }

    @Transactional
    @PreAuthorize("hasRole('HR_ADMIN')")
    public List<Balance> allocate(Long employeeId, Long typeId, int year, int days) {
        validateYear(year);
        reporting.lockOrganization();
        findEmployee(employeeId);
        requireActiveType(typeId);
        if (!leave.allocate(leave.ensureBalance(employeeId, typeId, year), days)) {
            throw new ConflictException("Allocation cannot be below reserved and used days");
        }
        return leave.balances(employeeId, year);
    }

    public PageResponse<Request> requests(LeaveStatus status, Pageable page) {
        return PageResponse.from(leave.list(SecurityUtils.getCurrentEmployeeId(), false, false, status, page));
    }

    @PreAuthorize("hasAnyRole('MANAGER', 'HR_ADMIN')")
    public PageResponse<Request> inbox(Pageable page) {
        return PageResponse.from(leave.list(SecurityUtils.getCurrentEmployeeId(), true,
                SecurityUtils.isHrAdmin(), LeaveStatus.PENDING, page));
    }

    @PreAuthorize("hasAnyRole('MANAGER', 'HR_ADMIN')")
    public PageResponse<OverviewItem> overview(LeaveStatus status, String search, Pageable page) {
        if (SecurityUtils.isHrAdmin()) {
            return PageResponse.from(leave.overview(null, status, search, page));
        }
        List<Long> reportIds = employees.findAllReportIds(SecurityUtils.getCurrentEmployeeId());
        if (reportIds.isEmpty()) {
            return PageResponse.from(Page.empty(page));
        }
        return PageResponse.from(leave.overview(reportIds, status, search, page));
    }

    public Detail get(Long id) {
        Request request = findRequest(id);
        List<Step> steps = leave.steps(id);
        approvals.requireVisibility(request, steps);
        return new Detail(request, steps);
    }

    @Transactional
    public Detail submit(Submission submission) {
        validateYear(submission.startDate().getYear());
        if (submission.endDate().isBefore(submission.startDate())
                || submission.startDate().getYear() != submission.endDate().getYear()) {
            throw new BusinessException("Choose an ordered date range within one calendar year");
        }
        int days = (int) submission.startDate().datesUntil(submission.endDate().plusDays(1))
                .filter(date -> date.getDayOfWeek() != DayOfWeek.SATURDAY && date.getDayOfWeek() != DayOfWeek.SUNDAY)
                .count();
        if (days == 0) {
            throw new BusinessException("The date range must include at least one weekday");
        }

        reporting.lockOrganization();
        Long employeeId = SecurityUtils.getCurrentEmployeeId();
        var employee = findEmployee(employeeId);
        if (employee.getEmploymentStatus() != EmploymentStatus.ACTIVE) {
            throw new AccessDeniedException("Employee must be active");
        }
        requireActiveType(submission.leaveTypeId());
        if (leave.overlaps(employeeId, submission.startDate(), submission.endDate())) {
            throw new ConflictException("This date range overlaps an existing leave request");
        }

        Long managerId = employee.getManager() == null ? null : employee.getManager().getId();
        var approvalPlan = approvals.plan(managerId);

        Long balance = leave.ensureBalance(employeeId, submission.leaveTypeId(), submission.startDate().getYear());
        if (!leave.reserve(balance, days)) {
            throw new ConflictException("Insufficient leave balance");
        }
        Long id = leave.insert(employeeId, balance, approvalPlan.workflowId(), submission, days);
        approvals.start(id, approvalPlan);
        return new Detail(findRequest(id), leave.steps(id));
    }

    @Transactional
    @PreAuthorize("hasAnyRole('MANAGER', 'HR_ADMIN')")
    public Detail decide(Long id, Decision decision) {
        reporting.lockOrganization();
        Request request = findRequest(id);
        LeaveStatus outcome = approvals.decide(request, leave.steps(id), decision);
        if (outcome != LeaveStatus.PENDING) {
            leave.settle(id, request.workingDays(), outcome == LeaveStatus.APPROVED);
            leave.setStatus(id, outcome);
        }
        return new Detail(findRequest(id), leave.steps(id));
    }

    private Request findRequest(Long id) {
        return leave.find(id).orElseThrow(() -> new ResourceNotFoundException("Leave request not found: " + id));
    }

    private com.workforce.employee.entity.Employee findEmployee(Long id) {
        return employees.findById(id).orElseThrow(() -> new ResourceNotFoundException("Employee not found: " + id));
    }

    private void requireActiveType(Long id) {
        if (!leave.typeActive(id).orElseThrow(() -> new ResourceNotFoundException("Leave type not found: " + id))) {
            throw new ConflictException("Leave type is inactive");
        }
    }

    private void validateYear(int year) {
        if (year < 1900 || year > 9999) {
            throw new BusinessException("Year must be between 1900 and 9999");
        }
    }
}