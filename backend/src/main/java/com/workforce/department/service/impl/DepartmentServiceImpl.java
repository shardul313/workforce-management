package com.workforce.department.service.impl;

import com.workforce.common.dto.PageResponse;
import com.workforce.common.exception.*;
import com.workforce.department.dto.*;
import com.workforce.department.entity.Department;
import com.workforce.department.mapper.DepartmentMapper;
import com.workforce.department.repository.DepartmentRepository;
import com.workforce.department.service.DepartmentService;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DepartmentServiceImpl
        implements DepartmentService {

    private final DepartmentRepository repository;
    private final DepartmentMapper mapper;
    private final JdbcTemplate jdbcTemplate;

    @Override
    @Transactional
    @PreAuthorize("hasRole('HR_ADMIN')")
    public DepartmentResponse create(
            DepartmentCreateRequest request
    ) {

        lockOrganization();

        String code = request.departmentCode()
                .trim()
                .toUpperCase(Locale.ROOT);

        if (repository.existsByDepartmentCodeIgnoreCase(code)) {

            throw new ConflictException(
                    "Department code already exists"
            );
        }

        Department parent = resolveParent(
                request.parentDepartmentId()
        );

        Department department = new Department();

        department.setDepartmentCode(code);
        department.setDepartmentName(
                request.departmentName().trim()
        );
        department.setDescription(request.description());
        department.setParentDepartment(parent);
        department.setActive(true);

        return mapper.toResponse(
                repository.saveAndFlush(department)
        );
    }

    @Override
    @Transactional
    @PreAuthorize("hasRole('HR_ADMIN')")
    public DepartmentResponse update(
            Long id,
            DepartmentUpdateRequest request
    ) {

        lockOrganization();

        Department department = findDepartment(id);

        Long parentId = request.parentDepartmentId();

        if (parentId != null) {

            if (id.equals(parentId)) {

                throw new BusinessException(
                    "Department cannot be its own parent"
                );
            }

            if (repository.wouldCreateCycle(id, parentId)) {

                throw new BusinessException(
                    "Department hierarchy cycle detected"
                );
            }
        }

        Department parent = resolveParent(parentId);

        department.setDepartmentName(
                request.departmentName().trim()
        );
        department.setDescription(request.description());
        department.setParentDepartment(parent);

        return mapper.toResponse(
                repository.saveAndFlush(department)
        );
    }

    @Override
    @PreAuthorize("isAuthenticated()")
    public DepartmentResponse getById(Long id) {

        return mapper.toResponse(findDepartment(id));
    }

    @Override
    @PreAuthorize("isAuthenticated()")
    public PageResponse<DepartmentResponse> getAll(
            String search,
            Boolean active,
            Pageable pageable
    ) {

        String keyword = search == null
                ? ""
                : search.trim();

        return PageResponse.from(
                repository.searchDepartments(
                        keyword,
                        active,
                        pageable
                ).map(mapper::toResponse)
        );
    }

    @Override
    @Transactional
    @PreAuthorize("hasRole('HR_ADMIN')")
    public void deactivate(Long id) {

        lockOrganization();

        Department department = findDepartment(id);

        if (!department.isActive()) {
            return;
        }

        if (repository.hasActiveEmployees(id)) {

            throw new ConflictException(
                "Department contains active employees"
            );
        }

        if (repository
                .existsByParentDepartment_IdAndActiveTrue(id)) {

            throw new ConflictException(
                "Department contains active subdepartments"
            );
        }

        if (repository.hasActivePositions(id)) {

            throw new ConflictException(
                "Department contains active positions"
            );
        }

        department.setActive(false);

        repository.saveAndFlush(department);
    }

    @Override
    @Transactional
    @PreAuthorize("hasRole('HR_ADMIN')")
    public DepartmentResponse activate(Long id) {

        lockOrganization();

        Department department = findDepartment(id);

        Department parent =
                department.getParentDepartment();

        if (parent != null && !parent.isActive()) {

            throw new BusinessException(
                "Activate the parent department first"
            );
        }

        department.setActive(true);

        return mapper.toResponse(
                repository.saveAndFlush(department)
        );
    }

    @Override
    @PreAuthorize("isAuthenticated()")
    public List<DepartmentTreeResponse> getTree() {

        List<Department> departments =
                repository
                    .findAllByOrderByDepartmentNameAsc();

        Map<Long, List<Department>> children =
                new HashMap<>();

        List<Department> roots = new ArrayList<>();

        for (Department department : departments) {

            Department parent =
                    department.getParentDepartment();

            if (parent == null) {

                roots.add(department);

            } else {

                children.computeIfAbsent(
                        parent.getId(),
                        key -> new ArrayList<>()
                ).add(department);
            }
        }

        return roots.stream()
                .map(root -> buildTree(root, children))
                .toList();
    }

    private DepartmentTreeResponse buildTree(
            Department department,
            Map<Long, List<Department>> children
    ) {

        List<DepartmentTreeResponse> childNodes =
                children.getOrDefault(
                        department.getId(),
                        List.of()
                )
                .stream()
                .map(child -> buildTree(child, children))
                .toList();

        return new DepartmentTreeResponse(
                department.getId(),
                department.getDepartmentCode(),
                department.getDepartmentName(),
                department.isActive(),
                childNodes
        );
    }

    private Department findDepartment(Long id) {

        return repository.findById(id)
                .orElseThrow(() ->
                    new ResourceNotFoundException(
                        "Department not found: " + id
                    )
                );
    }

    private Department resolveParent(Long parentId) {

        if (parentId == null) {
            return null;
        }

        Department parent = findDepartment(parentId);

        if (!parent.isActive()) {

            throw new BusinessException(
                "Parent department must be active"
            );
        }

        return parent;
    }

    private void lockOrganization() {

        jdbcTemplate.execute(
            "SELECT pg_advisory_xact_lock(71001)"
        );
    }
}