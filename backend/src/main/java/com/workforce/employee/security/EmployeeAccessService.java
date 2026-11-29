package com.workforce.employee.security;

import com.workforce.common.util.SecurityUtils;
import com.workforce.employee.repository.EmployeeRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.security.access.AccessDeniedException;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class EmployeeAccessService {

    private final EmployeeRepository employeeRepository;

    public List<Long> getAllowedEmployeeIds() {

        Long currentEmployeeId =
                SecurityUtils.getCurrentEmployeeId();

        List<Long> allowedIds = new ArrayList<>();

        allowedIds.add(currentEmployeeId);

        if (SecurityUtils.isManager()) {
            allowedIds.addAll(
                    employeeRepository.findAllReportIds(
                            currentEmployeeId
                    )
            );
        }

        return allowedIds;
    }

    public void validateViewAccess(Long employeeId) {

        if (SecurityUtils.isHrAdmin()) {
            return;
        }

        if (!getAllowedEmployeeIds().contains(employeeId)) {
            throw new AccessDeniedException(
                    "You cannot access this employee"
            );
        }
    }

    public boolean canViewPersonalDetails(Long employeeId) {

        return SecurityUtils.isHrAdmin()
                || SecurityUtils.getCurrentEmployeeId()
                        .equals(employeeId);
    }
}