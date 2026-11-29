package com.workforce.position.dto;

import jakarta.validation.constraints.*;
import java.time.LocalDate;

public record EndAssignmentRequest(
        @NotNull @PastOrPresent LocalDate endDate
) {}