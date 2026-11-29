package com.workforce.reporting.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

public record ManagerAssignmentRequest(

        @Positive
        Long managerId,

        @NotNull
        @PositiveOrZero
        Long version

) {}