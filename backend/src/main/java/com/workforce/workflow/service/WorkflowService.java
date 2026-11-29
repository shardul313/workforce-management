package com.workforce.workflow.service;

import com.workforce.common.dto.PageResponse;
import com.workforce.common.enums.ApproverType;
import com.workforce.common.exception.BusinessException;
import com.workforce.common.exception.ConflictException;
import com.workforce.common.exception.ResourceNotFoundException;
import com.workforce.reporting.repository.ReportingRepository;
import com.workforce.workflow.dto.WorkflowModels.*;
import com.workforce.workflow.repository.WorkflowRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

@Service
@RequiredArgsConstructor
@PreAuthorize("hasRole('HR_ADMIN')")
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class WorkflowService {
    private final WorkflowRepository workflows;
    private final ReportingRepository reporting;

    public PageResponse<Version> list(Pageable page) {
        return PageResponse.from(workflows.list(page));
    }

    public Detail active() {
        return details(workflows.active().orElseThrow(() -> new ResourceNotFoundException("No active leave workflow")));
    }

    public Detail get(Long id) {
        return details(find(id));
    }

    @Transactional
    public Detail create(CreateVersion request) {
        long hrSteps = request.steps().stream().filter(step -> step.approverType() == ApproverType.HR_ADMIN).count();
        if (hrSteps != 1) {
            throw new BusinessException("A leave workflow requires exactly one HR approval step");
        }
        reporting.lockOrganization();
        return details(find(workflows.insert(request.name().strip(), request.steps())));
    }

    @Transactional
    public Detail activate(Long id, ActivateVersion request) {
        reporting.lockOrganization();
        Version target = find(id);
        if (target.active()) {
            return details(target);
        }
        Long activeId = workflows.active()
                .map(version -> Objects.requireNonNull(version).id())
                .orElse(null);
        if (!Objects.equals(activeId, request.expectedActiveId())) {
            throw new ConflictException("The active workflow changed. Refresh before activating this version");
        }
        workflows.activate(id);
        return details(find(id));
    }

    private Version find(Long id) {
        return workflows.find(id)
                .orElseThrow(() -> new ResourceNotFoundException("Workflow version not found: " + id));
    }

    private Detail details(Version version) {
        return new Detail(version, workflows.steps(version.id()));
    }
}