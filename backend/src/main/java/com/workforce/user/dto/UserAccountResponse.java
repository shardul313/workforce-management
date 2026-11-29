package com.workforce.user.dto;

import com.workforce.common.enums.RoleName;
import java.time.Instant;
import java.util.List;

public record UserAccountResponse(
        Long id, Long employeeId, String employeeCode, String employeeName,
        String username, boolean enabled, List<RoleName> roles,
        Instant lastLoginAt, Instant createdAt, Instant updatedAt
) {}