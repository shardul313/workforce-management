package com.workforce.employee.dto;

import jakarta.validation.constraints.*;
import java.time.LocalDate;

public record EmployeeUpdateRequest(

        @NotBlank
        @Size(max = 100)
        String firstName,

        @NotBlank
        @Size(max = 100)
        String lastName,

        @NotBlank
        @Email
        @Size(max = 255)
        String email,

        @Size(max = 20)
        String phoneNumber,

        @Size(max = 2000)
        String address,

        @NotNull
        LocalDate dateOfJoining,

        @NotNull
        @Positive
        Long departmentId,

        @Positive
        Long positionId,

        @Positive
        Long managerId,

        @NotNull
        @PositiveOrZero
        Long version
) {}