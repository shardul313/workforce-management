package com.workforce.position.dto;

import jakarta.validation.constraints.*;

public record PositionCreateRequest(
        @NotBlank @Size(max = 30) @Pattern(regexp = "[A-Za-z0-9_-]+") String positionCode,
        @NotBlank @Size(max = 150) String title, @Size(max = 2000) String description,
        @NotNull @Positive Long departmentId, @Positive Long reportingPositionId
) {}