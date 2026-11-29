package com.workforce.position.dto;

import jakarta.validation.constraints.*;
import java.time.LocalDate;

public record PositionAssignmentRequest(
        @NotNull @Positive Long employeeId, @NotNull @PastOrPresent LocalDate startDate
) {}