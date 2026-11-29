package com.workforce.user.dto;

import jakarta.validation.constraints.*;
import com.workforce.common.enums.RoleName;
import java.util.Set;

public record CreateUserRequest(
        @NotNull @Positive Long employeeId,
        @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String username,
        String password,
        @NotEmpty Set<@NotNull RoleName> roles
) {
    @Override
    public String toString() {
        return "CreateUserRequest[employeeId=" + employeeId + ", username=" + username + ", roles=" + roles + "]";
    }
}