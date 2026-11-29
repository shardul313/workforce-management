package com.workforce.leave.dto;

import com.workforce.common.enums.ApprovalStatus;
import com.workforce.common.enums.ApproverType;
import com.workforce.common.enums.LeaveStatus;
import jakarta.validation.constraints.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class LeaveModels {
    private LeaveModels() {}

    public record Submission(
            @NotNull @Positive Long leaveTypeId,
            @NotNull LocalDate startDate,
            @NotNull LocalDate endDate,
            @NotBlank @Size(max = 2000) String reason
    ) {}

    public record Decision(
            @NotNull @Positive Long stepId,
            @NotNull Boolean approved,
            @Size(max = 2000) String comment
    ) {}

    public record Allocation(@NotNull @PositiveOrZero Integer allocatedDays) {}

    public record Balance(Long leaveTypeId, String code, String name, boolean active, int year,
            int allocatedDays, int reservedDays, int consumedDays, int availableDays) {}

    public record Request(Long id, Long employeeId, String employeeName, Long leaveTypeId, String leaveTypeName,
            LocalDate startDate, LocalDate endDate, int workingDays, String reason, LeaveStatus status,
            Long currentStepId, String currentStepName, Instant createdAt, Long workflowId, int workflowVersion) {}

    public record Step(Long id, int order, String name, ApproverType approverType, Long assignedApproverId,
            ApprovalStatus status, Long actedBy, String comment, Instant actedAt) {}

    public record OverviewItem(Long id, Long employeeId, String employeeName, String leaveTypeName,
            LocalDate startDate, LocalDate endDate, int workingDays, LeaveStatus status, String currentStepName) {}

    public record Detail(Request request, List<Step> steps) {}
}