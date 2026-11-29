package com.workforce.auth.dto;

import java.util.List;

public record LoginResponse(
        String accessToken,
        String tokenType,
        long expiresIn,
        Long userId,
        Long employeeId,
        String username,
        List<String> roles
) {
}