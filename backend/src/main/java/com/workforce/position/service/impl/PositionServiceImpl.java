package com.workforce.position.service.impl;

import com.workforce.common.dto.PageResponse;
import com.workforce.common.enums.EmploymentStatus;
import com.workforce.common.exception.*;
import com.workforce.common.util.SecurityUtils;
import com.workforce.department.repository.DepartmentRepository;
import com.workforce.employee.entity.Employee;
import com.workforce.employee.repository.EmployeeRepository;
import com.workforce.employee.security.EmployeeAccessService;
import com.workforce.position.dto.*;
import com.workforce.position.repository.*;
import com.workforce.position.service.PositionService;
import com.workforce.reporting.repository.ReportingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
@PreAuthorize("isAuthenticated()")
public class PositionServiceImpl implements PositionService {
    private final PositionRepository positions;
    private final EmployeePositionHistoryRepository history;
    private final EmployeeRepository employees;
    private final DepartmentRepository departments;
    private final EmployeeAccessService access;
    private final ReportingRepository reporting;

    @Override
    @Transactional
    @PreAuthorize("hasRole('HR_ADMIN')")
    public PositionResponse create(PositionCreateRequest request) {
        reporting.lockOrganization();
        String code = request.positionCode().toUpperCase(Locale.ROOT);
        if (positions.codeExists(code)) {
            throw new ConflictException("Position code already exists");
        }
        validateDepartment(request.departmentId());
        validateParent(null, request.reportingPositionId());
        return find(positions.insert(code, request.title().strip(), request.description(),
                request.departmentId(), request.reportingPositionId()));
    }

    @Override
    @Transactional
    @PreAuthorize("hasRole('HR_ADMIN')")
    public PositionResponse update(Long id, PositionUpdateRequest request) {
        reporting.lockOrganization();
        PositionResponse position = find(id);
        validateDepartment(request.departmentId());
        validateParent(id, request.reportingPositionId());
        if (!position.vacant() && !position.departmentId().equals(request.departmentId())) {
            throw new ConflictException("End the active assignment before changing departments");
        }
        positions.update(id, request.title().strip(), request.description(),
                request.departmentId(), request.reportingPositionId());
        return find(id);
    }

    @Override
    public PositionResponse get(Long id) {
        PositionResponse position = find(id);
        if (!SecurityUtils.isHrAdmin()) {
            if (position.vacant()) {
                throw new AccessDeniedException("You cannot access this position");
            }
            access.validateViewAccess(position.assignedEmployeeId());
        }
        return position;
    }

    @Override
    public PageResponse<PositionResponse> search(
            String search, Long department, Boolean active, Boolean vacant, Pageable page) {
        List<Long> allowed = SecurityUtils.isHrAdmin() ? null : access.getAllowedEmployeeIds();
        return PageResponse.from(positions.search(search, department, active, vacant, allowed, page));
    }

    @Override
    @PreAuthorize("hasRole('HR_ADMIN')")
    public PageResponse<PositionResponse> vacancies(Long department, Pageable page) {
        return PageResponse.from(positions.search("", department, true, true, null, page));
    }

    @Override
    @Transactional
    @PreAuthorize("hasRole('HR_ADMIN')")
    public PositionResponse setActive(Long id, boolean active) {
        reporting.lockOrganization();
        PositionResponse position = find(id);
        if (active) {
            validateDepartment(position.departmentId());
            validateParent(id, position.reportingPositionId());
        } else if (!position.vacant() || positions.hasActiveReports(id)) {
            throw new ConflictException("Position has an active assignment or active reporting positions");
        }
        positions.setActive(id, active);
        return find(id);
    }

    @Override
    @Transactional
    @PreAuthorize("hasRole('HR_ADMIN')")
    public PositionAssignmentResponse assign(Long id, PositionAssignmentRequest request) {
        reporting.lockOrganization();
        PositionResponse position = find(id);
        Employee employee = findEmployee(request.employeeId());
        if (!position.active() || employee.getEmploymentStatus() != EmploymentStatus.ACTIVE) {
            throw new BusinessException("Position and employee must be active");
        }
        if (!position.departmentId().equals(employee.getDepartment().getId())) {
            throw new BusinessException("Employee and position must belong to the same department");
        }
        if (!position.vacant()) {
            throw new ConflictException("Position already has an active assignment");
        }
        if (history.overlaps(employee.getId(), id, request.startDate())) {
            throw new ConflictException("Start date overlaps assignment history");
        }
        history.current(employee.getId()).ifPresent(previous -> {
            if (request.startDate().isBefore(previous.startDate())) {
                throw new BusinessException("Start date precedes the current assignment");
            }
            history.end(previous.id(), request.startDate());
        });
        return history.insert(employee.getId(), id, request.startDate());
    }

    @Override
    @Transactional
    @PreAuthorize("hasRole('HR_ADMIN')")
    public PositionAssignmentResponse end(Long id, EndAssignmentRequest request) {
        reporting.lockOrganization();
        PositionResponse position = find(id);
        if (position.vacant()) {
            throw new ResourceNotFoundException("Position has no active assignment");
        }
        PositionAssignmentResponse assignment = history.current(position.assignedEmployeeId()).orElseThrow();
        if (request.endDate().isBefore(assignment.startDate())) {
            throw new BusinessException("End date precedes the assignment start date");
        }
        return history.end(assignment.id(), request.endDate());
    }

    @Override
    public List<PositionAssignmentResponse> positionHistory(Long id) {
        find(id);
        var assignments = history.forPosition(id);
        if (SecurityUtils.isHrAdmin()) {
            return assignments;
        }
        var allowed = access.getAllowedEmployeeIds();
        var visible = assignments.stream().filter(row -> allowed.contains(row.employeeId())).toList();
        if (visible.isEmpty()) {
            throw new AccessDeniedException("You cannot access this position history");
        }
        return visible;
    }

    @Override
    public List<PositionAssignmentResponse> employeeHistory(Long id) {
        access.validateViewAccess(id);
        findEmployee(id);
        return history.forEmployee(id);
    }

    @Override
    public PositionAssignmentResponse current(Long id) {
        access.validateViewAccess(id);
        findEmployee(id);
        return history.current(id)
                .orElseThrow(() -> new ResourceNotFoundException("Employee has no active assignment"));
    }

    private PositionResponse find(Long id) {
        return positions.find(id).orElseThrow(() -> new ResourceNotFoundException("Position not found: " + id));
    }

    private Employee findEmployee(Long id) {
        return employees.findById(id).orElseThrow(() -> new ResourceNotFoundException("Employee not found: " + id));
    }

    private void validateDepartment(Long id) {
        var department = departments.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Department not found: " + id));
        if (!department.isActive()) {
            throw new BusinessException("Department must be active");
        }
    }

    private void validateParent(Long id, Long parentId) {
        if (parentId == null) {
            return;
        }
        if (!find(parentId).active()) {
            throw new BusinessException("Reporting position must be active");
        }
        if (id != null && positions.wouldCreateCycle(id, parentId)) {
            throw new BusinessException("Circular position reporting relationship");
        }
    }
}