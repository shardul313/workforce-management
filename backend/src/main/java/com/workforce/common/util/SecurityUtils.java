package com.workforce.common.util;

import com.workforce.common.enums.RoleName;
import com.workforce.security.CustomUserDetails;

import org.springframework.security.authentication
        .AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context
        .SecurityContextHolder;

public final class SecurityUtils {

    private SecurityUtils() {
    }

    public static CustomUserDetails getCurrentUser() {

        Authentication authentication =
                SecurityContextHolder
                        .getContext()
                        .getAuthentication();

        if (authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal()
                     instanceof CustomUserDetails user)) {

            throw new AuthenticationCredentialsNotFoundException(
                    "User is not authenticated"
            );
        }

        return user;
    }

    public static Long getCurrentUserId() {
        return getCurrentUser().userId();
    }

    public static Long getCurrentEmployeeId() {
        return getCurrentUser().employeeId();
    }

    public static String getCurrentUsername() {
        return getCurrentUser().getUsername();
    }

    public static boolean hasRole(RoleName role) {

        String authority = "ROLE_" + role.name();

        return getCurrentUser()
                .getAuthorities()
                .stream()
                .anyMatch(item ->
                        authority.equals(item.getAuthority())
                );
    }

    public static boolean isHrAdmin() {
        return hasRole(RoleName.HR_ADMIN);
    }

    public static boolean isManager() {
        return hasRole(RoleName.MANAGER);
    }

    public static boolean isEmployee() {
        return hasRole(RoleName.EMPLOYEE);
    }
}