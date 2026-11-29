package com.workforce.user.service;

import com.workforce.common.dto.PageResponse;
import com.workforce.common.enums.EmploymentStatus;
import com.workforce.common.enums.RoleName;
import com.workforce.common.exception.*;
import com.workforce.common.util.SecurityUtils;
import com.workforce.employee.repository.EmployeeRepository;
import com.workforce.reporting.repository.ReportingRepository;
import com.workforce.user.dto.*;
import com.workforce.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
@PreAuthorize("hasRole('HR_ADMIN')")
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class UserAccountService {
    private final UserAccountRepository accounts;
    private final EmployeeRepository employees;
    private final ReportingRepository reporting;
    private final PasswordEncoder passwordEncoder;

    public UserAccountResponse get(Long id) {
        return accounts.find(id).orElseThrow(() -> new ResourceNotFoundException("User account not found: " + id));
    }

    public PageResponse<UserAccountResponse> search(String search, Boolean enabled, RoleName role, Pageable page) {
        return PageResponse.from(accounts.search(search, enabled, role, page));
    }

    @Transactional
    public UserAccountResponse create(CreateUserRequest request) {
        String hash = encode(request.password());
        lockAndVerifyAdmin();
        requireActiveEmployee(request.employeeId());
        Long id = accounts.insert(request.employeeId(), request.username().toLowerCase(Locale.ROOT), hash);
        accounts.replaceRoles(id, request.roles());
        return get(id);
    }

    @Transactional
    public UserAccountResponse updateRoles(Long id, Set<RoleName> roles) {
        lockAndVerifyAdmin();
        var account = get(id);
        if (id.equals(SecurityUtils.getCurrentUserId()) && !roles.contains(RoleName.HR_ADMIN)) {
            throw new ConflictException("You cannot remove your own HR administrator role");
        }
        if (!Set.copyOf(account.roles()).equals(roles)) {
            accounts.replaceRoles(id, roles);
            accounts.touch(id);
        }
        return get(id);
    }

    @Transactional
    public UserAccountResponse setEnabled(Long id, boolean enabled) {
        lockAndVerifyAdmin();
        var account = get(id);
        if (enabled) {
            requireActiveEmployee(account.employeeId());
        } else if (id.equals(SecurityUtils.getCurrentUserId())) {
            throw new ConflictException("You cannot disable your own account");
        }
        accounts.setEnabled(id, enabled);
        return get(id);
    }

    @Transactional
    public void resetPassword(Long id, String password) {
        String hash = encode(password);
        lockAndVerifyAdmin();
        get(id);
        accounts.resetPassword(id, hash);
    }

    private void lockAndVerifyAdmin() {
        reporting.lockOrganization();
        var actor = get(SecurityUtils.getCurrentUserId());
        if (!actor.enabled() || !actor.roles().contains(RoleName.HR_ADMIN)) {
            throw new AccessDeniedException("HR administrator access is required");
        }
    }

    private void requireActiveEmployee(Long id) {
        var employee = employees.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Employee not found: " + id));
        if (employee.getEmploymentStatus() != EmploymentStatus.ACTIVE) {
            throw new ConflictException("Employee must be active");
        }
    }

    private String encode(String password) {
        if (password == null || password.isBlank() || password.length() < 8) {
            throw new BusinessException("Password must have at least 8 characters");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BusinessException("Password must be at most 72 UTF-8 bytes");
        }
        return passwordEncoder.encode(password);
    }
}