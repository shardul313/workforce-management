package com.workforce.position.dto;

import jakarta.validation.constraints.*;

public record PositionUpdateRequest(
        @NotBlank @Size(max = 150) String title, @Size(max = 2000) String description,
        @NotNull @Positive Long departmentId, @Positive Long reportingPositionId
) {}