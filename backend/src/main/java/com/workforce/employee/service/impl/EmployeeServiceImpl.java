package com.workforce.employee.service.impl;

import com.workforce.common.dto.PageResponse;
import com.workforce.common.enums.EmploymentStatus;
import com.workforce.common.exception.*;
import com.workforce.common.util.SecurityUtils;

import com.workforce.department.entity.Department;
import com.workforce.department.repository.DepartmentRepository;

import com.workforce.employee.dto.*;
import com.workforce.employee.entity.Employee;
import com.workforce.employee.mapper.EmployeeMapper;
import com.workforce.employee.repository.EmployeeRepository;
import com.workforce.employee.security.EmployeeAccessService;
import com.workforce.employee.service.EmployeeService;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EmployeeServiceImpl implements EmployeeService {

    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final EmployeeMapper employeeMapper;
    private final EmployeeAccessService accessService;
    private final JdbcTemplate jdbcTemplate;

    @Override
    @Transactional
    @PreAuthorize("hasRole('HR_ADMIN')")
    public EmployeeResponse create(
            EmployeeCreateRequest request
    ) {

        lockOrganization();

        String employeeCode = request.employeeId()
                .trim().toUpperCase(Locale.ROOT);

        String email = normalizeEmail(request.email());

        if (employeeRepository
                .existsByEmployeeIdIgnoreCase(employeeCode)) {

            throw new ConflictException(
                    "Employee ID already exists"
            );
        }

        if (employeeRepository.existsByEmailIgnoreCase(email)) {
            throw new ConflictException(
                    "Employee email already exists"
            );
        }

        Department department =
                resolveDepartment(request.departmentId());

        Employee manager =
                resolveManager(request.managerId(), null);

        if (request.employmentStatus() == EmploymentStatus.INACTIVE
                && request.positionId() != null) {

            throw new BusinessException(
                    "Inactive employee cannot hold an active position"
            );
        }

        Employee employee = new Employee();

        employee.setEmployeeId(employeeCode);
        employee.setFirstName(request.firstName().trim());
        employee.setLastName(request.lastName().trim());
        employee.setEmail(email);
        employee.setPhoneNumber(request.phoneNumber());
        employee.setAddress(request.address());
        employee.setDateOfJoining(request.dateOfJoining());
        employee.setDepartment(department);
        employee.setManager(manager);
        employee.setEmploymentStatus(request.employmentStatus());

        Employee saved =
                employeeRepository.saveAndFlush(employee);

        changePosition(
                saved.getId(),
                department.getId(),
                request.positionId()
        );

        if (saved.getEmploymentStatus() == EmploymentStatus.ACTIVE) {
            initializeLeaveBalances(saved.getId());
        }

        return employeeMapper.toResponse(saved);
    }

    @Override
    @Transactional
    @PreAuthorize("hasRole('HR_ADMIN')")
    public EmployeeResponse update(
            Long id,
            EmployeeUpdateRequest request
    ) {

        lockOrganization();

        Employee employee = findEmployee(id);

        if (!Objects.equals(
                employee.getVersion(), request.version())) {

            throw new ConflictException(
                    "Employee record was modified. Refresh and retry."
            );
        }

        if (employee.getEmploymentStatus()
                == EmploymentStatus.INACTIVE) {

            throw new BusinessException(
                    "Inactive employee cannot be updated"
            );
        }

        String email = normalizeEmail(request.email());

        if (employeeRepository
                .existsByEmailIgnoreCaseAndIdNot(email, id)) {

            throw new ConflictException(
                    "Employee email already exists"
            );
        }

        Department department =
                resolveDepartment(request.departmentId());

        Employee manager =
                resolveManager(request.managerId(), id);

        employee.setFirstName(request.firstName().trim());
        employee.setLastName(request.lastName().trim());
        employee.setEmail(email);
        employee.setPhoneNumber(request.phoneNumber());
        employee.setAddress(request.address());
        employee.setDateOfJoining(request.dateOfJoining());
        employee.setDepartment(department);
        employee.setManager(manager);

        Employee saved =
                employeeRepository.saveAndFlush(employee);

        changePosition(
                id,
                department.getId(),
                request.positionId()
        );

        return employeeMapper.toResponse(saved);
    }

    @Override
    @PreAuthorize("isAuthenticated()")
    public EmployeeResponse getById(Long id) {

        accessService.validateViewAccess(id);

        return employeeMapper.toResponse(findEmployee(id));
    }

    @Override
    @PreAuthorize("isAuthenticated()")
    public PageResponse<EmployeeResponse> getAll(
            String search,
            Long departmentId,
            EmploymentStatus status,
            Pageable pageable
    ) {

        String normalizedSearch =
                search == null ? "" : search.trim();

        Page<Employee> employees;

        if (SecurityUtils.isHrAdmin()) {

            employees = employeeRepository.searchAll(
                    normalizedSearch,
                    departmentId,
                    status,
                    pageable
            );

        } else {

            employees = employeeRepository.searchScoped(
                    accessService.getAllowedEmployeeIds(),
                    normalizedSearch,
                    departmentId,
                    status,
                    pageable
            );
        }

        return PageResponse.from(
                employees.map(employeeMapper::toResponse)
        );
    }

    @Override
    @Transactional
    @PreAuthorize("hasRole('HR_ADMIN')")
    public void deactivate(Long id) {

        lockOrganization();

        Employee employee = findEmployee(id);

        if (employee.getEmploymentStatus()
                == EmploymentStatus.INACTIVE) {
            return;
        }

        if (id.equals(SecurityUtils.getCurrentEmployeeId())) {
            throw new BusinessException(
                    "You cannot deactivate your own account"
            );
        }

        if (employeeRepository
                .existsByManager_IdAndEmploymentStatus(
                        id, EmploymentStatus.ACTIVE)) {

            throw new ConflictException(
                    "Reassign active direct reports before deactivation"
            );
        }

        Boolean pendingApprovals = jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1
                    FROM leave_request_steps
                    WHERE assigned_approver_id = ?
                    AND status IN ('PENDING', 'WAITING')
                )
                """, Boolean.class, id);

        if (Boolean.TRUE.equals(pendingApprovals)) {
            throw new ConflictException(
                    "Employee has outstanding approval responsibilities"
            );
        }

        Boolean pendingLeave = jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1
                    FROM leave_requests
                    WHERE employee_id = ?
                    AND status = 'PENDING'
                )
                """, Boolean.class, id);

        if (Boolean.TRUE.equals(pendingLeave)) {
            throw new ConflictException(
                    "Resolve pending leave requests before deactivation"
            );
        }

        closePositionAssignment(id);

        jdbcTemplate.update("""
                UPDATE users
                SET is_enabled = FALSE, token_version = token_version + 1, updated_at = now()
                WHERE employee_id = ?
                """, id);

        employee.setEmploymentStatus(
                EmploymentStatus.INACTIVE
        );

        employeeRepository.saveAndFlush(employee);
    }

    @Override
    @PreAuthorize("isAuthenticated()")
    public EmployeeResponse getMyProfile() {

        Employee employee = findEmployee(
                SecurityUtils.getCurrentEmployeeId()
        );

        return employeeMapper.toResponse(employee);
    }

    @Override
    @Transactional
    @PreAuthorize("isAuthenticated()")
    public EmployeeResponse updateMyProfile(
            SelfServiceUpdateRequest request
    ) {

        lockOrganization();

        Employee employee = findEmployee(
                SecurityUtils.getCurrentEmployeeId()
        );

        if (employee.getEmploymentStatus()
                != EmploymentStatus.ACTIVE) {

            throw new BusinessException(
                    "Employee is inactive"
            );
        }

        if (request.phoneNumber() != null) {
            employee.setPhoneNumber(request.phoneNumber());
        }

        if (request.address() != null) {
            employee.setAddress(request.address());
        }

        return employeeMapper.toResponse(
                employeeRepository.saveAndFlush(employee)
        );
    }

    private Employee findEmployee(Long id) {

        return employeeRepository.findById(id)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Employee not found: " + id
                        )
                );
    }

    private Department resolveDepartment(Long departmentId) {

        Department department =
                departmentRepository.findById(departmentId)
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Department not found: "
                                                + departmentId
                                )
                        );

        if (!department.isActive()) {
            throw new BusinessException(
                    "Department must be active"
            );
        }

        return department;
    }

    private Employee resolveManager(
            Long managerId,
            Long employeeId
    ) {

        if (managerId == null) {
            return null;
        }

        if (managerId.equals(employeeId)) {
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

        Boolean eligibleManager = jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1
                    FROM users u
                    JOIN user_roles ur ON ur.user_id = u.id
                    JOIN roles r ON r.id = ur.role_id
                    WHERE u.employee_id = ?
                    AND u.is_enabled = TRUE
                    AND r.role_name IN ('MANAGER', 'HR_ADMIN')
                )
                """, Boolean.class, managerId);

        if (!Boolean.TRUE.equals(eligibleManager)) {
            throw new BusinessException(
                    "Employee is not an eligible reporting manager"
            );
        }

        if (employeeId != null
                && employeeRepository.wouldCreateCycle(
                        employeeId, managerId)) {

            throw new BusinessException(
                    "Circular reporting relationship detected"
            );
        }

        return manager;
    }

    private void changePosition(
            Long employeeId,
            Long departmentId,
            Long positionId
    ) {

        List<Long> currentPositions = jdbcTemplate.query("""
                SELECT position_id
                FROM employee_position_history
                WHERE employee_id = ?
                AND end_date IS NULL
                """,
                (rs, rowNum) -> rs.getLong("position_id"),
                employeeId
        );

        Long currentPositionId = currentPositions.isEmpty()
                ? null
                : currentPositions.get(0);

        if (positionId != null) {

            Boolean validPosition = jdbcTemplate.queryForObject("""
                    SELECT EXISTS (
                        SELECT 1
                        FROM positions
                        WHERE id = ?
                        AND department_id = ?
                        AND is_active = TRUE
                    )
                    """,
                    Boolean.class,
                    positionId,
                    departmentId
            );

            if (!Boolean.TRUE.equals(validPosition)) {
                throw new BusinessException(
                        "Position must be active and belong to the department"
                );
            }
        }

        if (Objects.equals(currentPositionId, positionId)) {
            return;
        }

        if (positionId != null) {

            Boolean occupied = jdbcTemplate.queryForObject("""
                    SELECT EXISTS (
                        SELECT 1
                        FROM employee_position_history
                        WHERE position_id = ?
                        AND end_date IS NULL
                        AND employee_id <> ?
                    )
                    """,
                    Boolean.class,
                    positionId,
                    employeeId
            );

            if (Boolean.TRUE.equals(occupied)) {
                throw new ConflictException(
                        "Position is already assigned"
                );
            }
        }

        closePositionAssignment(employeeId);

        if (positionId != null) {

            jdbcTemplate.update("""
                    INSERT INTO employee_position_history (
                        employee_id,
                        position_id,
                        start_date
                    )
                    VALUES (?, ?, CURRENT_DATE)
                    """, employeeId, positionId);
        }
    }

    private void closePositionAssignment(Long employeeId) {

        jdbcTemplate.update("""
                UPDATE employee_position_history
                SET end_date = CURRENT_DATE
                WHERE employee_id = ?
                AND end_date IS NULL
                """, employeeId);
    }

    private void initializeLeaveBalances(Long employeeId) {

        jdbcTemplate.update("""
                INSERT INTO leave_balances (
                    employee_id,
                    leave_type_id,
                    balance_year,
                    allocated_days
                )
                SELECT ?, id,
                       EXTRACT(YEAR FROM CURRENT_DATE)::INTEGER,
                       annual_days
                FROM leave_types
                WHERE is_active = TRUE
                ON CONFLICT (
                    employee_id,
                    leave_type_id,
                    balance_year
                )
                DO NOTHING
                """, employeeId);
    }

    private String normalizeEmail(String email) {

        return email.trim().toLowerCase(Locale.ROOT);
    }

    private void lockOrganization() {

        jdbcTemplate.execute(
                "SELECT pg_advisory_xact_lock(71001)"
        );
    }
}