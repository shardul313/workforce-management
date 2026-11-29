package com.workforce.workflow.repository;

import com.workforce.common.enums.ApproverType;
import com.workforce.workflow.dto.WorkflowModels.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class WorkflowRepository {
    private static final String CODE = "DEFAULT_LEAVE";

    private static final RowMapper<Version> VERSION_MAPPER = (rs, row) -> new Version(
            rs.getLong("id"), rs.getString("workflow_code"), rs.getInt("version"), rs.getString("name"),
            rs.getBoolean("is_active"), rs.getTimestamp("created_at").toInstant());

    private final JdbcTemplate jdbc;

    public Optional<Version> active() {
        return jdbc.query("""
                SELECT * FROM approval_workflows WHERE workflow_code = ? AND is_active
                """, VERSION_MAPPER, CODE).stream().findFirst();
    }

    public Optional<Version> find(Long id) {
        return jdbc.query("""
                SELECT * FROM approval_workflows WHERE workflow_code = ? AND id = ?
                """, VERSION_MAPPER, CODE, id).stream().findFirst();
    }

    public Page<Version> list(Pageable page) {
        Long total = jdbc.queryForObject(
                "SELECT count(*) FROM approval_workflows WHERE workflow_code = ?", Long.class, CODE);
        List<Version> versions = jdbc.query("""
                SELECT * FROM approval_workflows WHERE workflow_code = ?
                ORDER BY version DESC LIMIT ? OFFSET ?
                """, VERSION_MAPPER, CODE, page.getPageSize(), page.getOffset());
        return new PageImpl<>(versions, page, total);
    }

    public List<Step> steps(Long id) {
        return jdbc.query("""
                SELECT step_order, step_name, approver_type
                FROM approval_steps WHERE workflow_id = ? ORDER BY step_order
                """, (rs, row) -> new Step(rs.getInt("step_order"), rs.getString("step_name"),
                ApproverType.valueOf(rs.getString("approver_type"))), id);
    }

    public Long insert(String name, List<StepInput> steps) {
        Long id = jdbc.queryForObject("""
                INSERT INTO approval_workflows (workflow_code, version, name)
                SELECT ?, coalesce(max(version), 0) + 1, ?
                FROM approval_workflows WHERE workflow_code = ?
                RETURNING id
                """, Long.class, CODE, name, CODE);
        for (int index = 0; index < steps.size(); index++) {
            StepInput step = steps.get(index);
            jdbc.update("""
                    INSERT INTO approval_steps (workflow_id, step_order, step_name, approver_type)
                    VALUES (?, ?, ?, ?)
                    """, id, index + 1, step.name().strip(), step.approverType().name());
        }
        return id;
    }

    public void activate(Long id) {
        jdbc.update("UPDATE approval_workflows SET is_active = false WHERE workflow_code = ? AND is_active", CODE);
        int updated = jdbc.update("UPDATE approval_workflows SET is_active = true WHERE workflow_code = ? AND id = ?",
                CODE, id);
        if (updated != 1) {
            throw new IllegalStateException("Workflow version disappeared during activation");
        }
    }
}