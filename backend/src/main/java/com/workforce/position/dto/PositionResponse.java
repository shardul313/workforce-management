package com.workforce.position.dto;

import java.time.Instant;

public record PositionResponse(
        Long id, String positionCode, String title, String description, Long departmentId,
        String departmentName, Long reportingPositionId, String reportingPositionTitle,
        boolean active, boolean vacant, Long assignedEmployeeId, String assignedEmployeeName,
        Instant createdAt, Instant updatedAt
) {}