package com.workforce.user.dto;

import jakarta.validation.constraints.*;
import com.workforce.common.enums.RoleName;
import java.util.Set;

public record UpdateUserRolesRequest(
        @NotEmpty Set<@NotNull RoleName> roles
) {}