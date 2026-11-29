package com.workforce.position.dto;

import java.time.LocalDate;
import java.time.Instant;

public record PositionAssignmentResponse(
        Long id, Long employeeId, String employeeCode, String employeeName, Long positionId,
        String positionCode, String positionTitle, LocalDate startDate, LocalDate endDate,
        boolean active, Instant createdAt
) {}