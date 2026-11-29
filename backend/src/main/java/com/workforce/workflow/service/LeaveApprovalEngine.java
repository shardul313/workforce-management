package com.workforce.workflow.service;

import com.workforce.common.enums.ApproverType;
import com.workforce.common.enums.ApprovalStatus;
import com.workforce.common.enums.LeaveStatus;
import com.workforce.common.exception.BusinessException;
import com.workforce.common.exception.ConflictException;
import com.workforce.common.util.SecurityUtils;
import com.workforce.leave.dto.LeaveModels.Decision;
import com.workforce.leave.dto.LeaveModels.Request;
import com.workforce.leave.dto.LeaveModels.Step;
import com.workforce.leave.repository.LeaveRepository;
import com.workforce.reporting.repository.ReportingRepository;
import com.workforce.workflow.dto.WorkflowModels;
import com.workforce.workflow.repository.WorkflowRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class LeaveApprovalEngine {
    private final WorkflowRepository workflows;
    private final LeaveRepository leave;
    private final ReportingRepository reporting;

    public record PlannedStep(WorkflowModels.Step definition, Long assignee) {}

    public record Plan(Long workflowId, List<PlannedStep> steps) {}

    public Plan plan(Long managerId) {
        var version = workflows.active().orElseThrow(() -> new ConflictException("No active leave approval workflow"));
        boolean hasManager = managerId != null && reporting.isEligibleManager(managerId);
        var steps = workflows.steps(version.id()).stream()
                .filter(step -> step.approverType() != ApproverType.DIRECT_MANAGER || hasManager)
                .map(step -> new PlannedStep(step, step.approverType() == ApproverType.DIRECT_MANAGER ? managerId : null))
                .toList();
        if (steps.isEmpty()) {
            throw new ConflictException("No approval step is available for this request");
        }
        return new Plan(version.id(), steps);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void start(Long requestId, Plan plan) {
        for (PlannedStep step : plan.steps()) {
            var definition = step.definition();
            leave.insertStep(requestId, definition.order(), definition.name(), definition.approverType(), step.assignee());
        }
        if (!leave.openNext(requestId)) {
            throw new IllegalStateException("Request has no initial approval step");
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public LeaveStatus decide(Request request, List<Step> steps, Decision decision) {
        String comment = decision.comment() == null ? null : decision.comment().strip();
        boolean approved = Boolean.TRUE.equals(decision.approved());
        if (!approved && (comment == null || comment.isEmpty())) {
            throw new BusinessException("A rejection reason is required");
        }

        requireVisibility(request, steps);
        Long actor = SecurityUtils.getCurrentEmployeeId();
        if (actor.equals(request.employeeId())) {
            throw new AccessDeniedException("You cannot decide your own leave request");
        }
        if (!decision.stepId().equals(request.currentStepId())) {
            throw new ConflictException("This approval step is no longer current");
        }
        Step current = steps.stream()
                .filter(step -> step.status() == ApprovalStatus.PENDING && step.id().equals(decision.stepId()))
                .findFirst().orElseThrow(() -> new ConflictException("This approval step is no longer current"));
        if (!(current.approverType() == ApproverType.HR_ADMIN ? SecurityUtils.isHrAdmin()
                : actor.equals(current.assignedApproverId()))) {
            throw new AccessDeniedException("This approval step is assigned to another approver");
        }

        LeaveStatus outcome = approved ? LeaveStatus.APPROVED : LeaveStatus.REJECTED;
        leave.recordDecision(request.id(), current.id(), actor, outcome,
                comment == null || comment.isEmpty() ? null : comment);
        if (!approved) {
            leave.skipWaiting(request.id());
            return outcome;
        }
        return leave.openNext(request.id()) ? LeaveStatus.PENDING : outcome;
    }

    public void requireVisibility(Request request, List<Step> steps) {
        Long actor = SecurityUtils.getCurrentEmployeeId();
        if (!actor.equals(request.employeeId()) && !SecurityUtils.isHrAdmin()
                && steps.stream().noneMatch(step -> actor.equals(step.assignedApproverId()))) {
            throw new AccessDeniedException("You cannot view this leave request");
        }
    }
}