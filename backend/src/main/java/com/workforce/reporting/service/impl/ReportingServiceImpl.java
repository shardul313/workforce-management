package com.workforce.reporting.service.impl;

import com.workforce.common.enums.EmploymentStatus;
import com.workforce.common.exception.*;
import com.workforce.common.util.SecurityUtils;

import com.workforce.employee.entity.Employee;
import com.workforce.employee.repository.EmployeeRepository;
import com.workforce.employee.security.EmployeeAccessService;

import com.workforce.reporting.dto.*;
import com.workforce.reporting.repository.ReportingRepository;
import com.workforce.reporting.service.ReportingService;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.prepost.PreAuthorize;

import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReportingServiceImpl implements ReportingService {

    private final ReportingRepository reportingRepository;
    private final EmployeeRepository employeeRepository;
    private final EmployeeAccessService employeeAccessService;

    @Override
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'MANAGER')")
    public List<ReportingEmployeeResponse> getDirectReports(
            Long employeeId
    ) {

        validateAccess(employeeId);

        return reportingRepository.findDirectReports(employeeId);
    }

    @Override
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'MANAGER')")
    public List<ReportingEmployeeResponse> getIndirectReports(
            Long employeeId
    ) {

        validateAccess(employeeId);

        return reportingRepository.findIndirectReports(employeeId);
    }

    @Override
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'MANAGER')")
    public List<ReportingEmployeeResponse> getAllReports(
            Long employeeId
    ) {

        validateAccess(employeeId);

        return reportingRepository.findAllReports(employeeId);
    }

    @Override
    @PreAuthorize("isAuthenticated()")
    public List<ReportingEmployeeResponse> getReportingChain(
            Long employeeId
    ) {

        validateAccess(employeeId);

        return reportingRepository.findReportingChain(employeeId);
    }

    @Override
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'MANAGER')")
    public ReportingTreeResponse getEmployeeTree(
            Long employeeId
    ) {

        validateAccess(employeeId);

        return buildEmployeeTree(employeeId);
    }

    @Override
    @PreAuthorize("hasRole('HR_ADMIN')")
    public List<ReportingTreeResponse> getOrganizationTree() {

        List<ReportingEmployeeResponse> employees =
                reportingRepository.findOrganization();

        Map<Long, List<ReportingEmployeeResponse>> childrenMap =
                buildChildrenMap(employees);

        return employees.stream()
                .filter(employee -> employee.managerId() == null)
                .map(employee -> buildTree(employee, childrenMap))
                .toList();
    }

    @Override
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'MANAGER')")
    public ReportingTreeResponse getMyTeam() {

        Long employeeId = SecurityUtils.getCurrentEmployeeId();

        return buildEmployeeTree(employeeId);
    }

    @Override
    @PreAuthorize("isAuthenticated()")
    public List<ReportingEmployeeResponse> getMyReportingChain() {

        Long employeeId = SecurityUtils.getCurrentEmployeeId();

        return reportingRepository.findReportingChain(employeeId);
    }

    @Override
    @PreAuthorize("hasRole('HR_ADMIN')")
    public List<ReportingEmployeeResponse> getEligibleManagers(
            Long employeeId
    ) {

        Employee employee = findEmployee(employeeId);

        if (employee.getEmploymentStatus()
                != EmploymentStatus.ACTIVE) {

            throw new BusinessException(
                    "Employee must be active"
            );
        }

        return reportingRepository.findEligibleManagers(employeeId);
    }

    @Override
    @Transactional
    @PreAuthorize("hasRole('HR_ADMIN')")
    public ReportingEmployeeResponse assignManager(
            Long employeeId,
            ManagerAssignmentRequest request
    ) {

        reportingRepository.lockOrganization();

        Employee employee = findEmployee(employeeId);

        if (!Objects.equals(
                employee.getVersion(),
                request.version())) {

            throw new ConflictException(
                    "Employee record was modified. Refresh and retry."
            );
        }

        if (employee.getEmploymentStatus()
                != EmploymentStatus.ACTIVE) {

            throw new BusinessException(
                    "Employee must be active"
            );
        }

        Long managerId = request.managerId();

        if (managerId == null) {

            employee.setManager(null);

        } else {

            Employee manager = validateManager(
                    employeeId,
                    managerId
            );

            employee.setManager(manager);
        }

        employeeRepository.saveAndFlush(employee);

        return reportingRepository.findEmployee(employeeId)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Employee not found: " + employeeId
                        )
                );
    }

    private Employee validateManager(
            Long employeeId,
            Long managerId
    ) {

        if (employeeId.equals(managerId)) {

            throw new BusinessException(
                    "Employee cannot be their own manager"
            );
        }

        Employee manager = findEmployee(managerId);

        if (manager.getEmploymentStatus()
                != EmploymentStatus.ACTIVE) {

            throw new BusinessException(
                    "Manager must be active"
            );
        }

        if (!reportingRepository.isEligibleManager(managerId)) {

            throw new BusinessException(
                    "Employee is not an eligible reporting manager"
            );
        }

        if (employeeRepository.wouldCreateCycle(
                employeeId,
                managerId)) {

            throw new BusinessException(
                    "Circular reporting relationship detected"
            );
        }

        return manager;
    }

    private void validateAccess(Long employeeId) {

        employeeAccessService.validateViewAccess(employeeId);

        findEmployee(employeeId);
    }

    private Employee findEmployee(Long employeeId) {

        return employeeRepository.findById(employeeId)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Employee not found: " + employeeId
                        )
                );
    }

    private ReportingTreeResponse buildEmployeeTree(
            Long employeeId
    ) {

        ReportingEmployeeResponse root =
                reportingRepository.findEmployee(employeeId)
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Employee not found: "
                                                + employeeId
                                )
                        );

        List<ReportingEmployeeResponse> descendants =
                reportingRepository.findAllReports(employeeId);

        Map<Long, List<ReportingEmployeeResponse>> childrenMap =
                buildChildrenMap(descendants);

        return buildTree(root, childrenMap);
    }

    private Map<Long, List<ReportingEmployeeResponse>>
    buildChildrenMap(
            List<ReportingEmployeeResponse> employees
    ) {

        Map<Long, List<ReportingEmployeeResponse>> childrenMap =
                new HashMap<>();

        for (ReportingEmployeeResponse employee : employees) {

            if (employee.managerId() != null) {

                childrenMap.computeIfAbsent(
                        employee.managerId(),
                        key -> new ArrayList<>()
                ).add(employee);
            }
        }

        return childrenMap;
    }

    private ReportingTreeResponse buildTree(
            ReportingEmployeeResponse employee,
            Map<Long, List<ReportingEmployeeResponse>> childrenMap
    ) {

        List<ReportingTreeResponse> children =
                childrenMap.getOrDefault(
                                employee.id(),
                                Collections.emptyList()
                        )
                        .stream()
                        .map(child ->
                                buildTree(child, childrenMap)
                        )
                        .toList();

        return new ReportingTreeResponse(
                employee.id(),
                employee.employeeId(),
                employee.firstName(),
                employee.lastName(),
                employee.departmentId(),
                employee.departmentName(),
                employee.positionTitle(),
                employee.employmentStatus(),
                employee.version(),
                employee.level(),
                children
        );
    }
}