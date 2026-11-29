package com.workforce.workflow.dto;

import com.workforce.common.enums.ApproverType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.List;

public final class WorkflowModels {
    private WorkflowModels() {}

    public record CreateVersion(
            @NotBlank @Size(max = 150) String name,
            @NotEmpty @Size(max = 2) List<@NotNull @Valid StepInput> steps
    ) {}

    public record StepInput(
            @NotBlank @Size(max = 150) String name,
            @NotNull ApproverType approverType
    ) {}

    public record ActivateVersion(@Positive Long expectedActiveId) {}

    public record Version(Long id, String code, int version, String name, boolean active, Instant createdAt) {}

    public record Step(int order, String name, ApproverType approverType) {}

    public record Detail(Version workflow, List<Step> steps) {}
}