package com.workforce.leave.repository;

import com.workforce.common.enums.ApproverType;
import com.workforce.common.enums.ApprovalStatus;
import com.workforce.common.enums.LeaveStatus;
import com.workforce.leave.dto.LeaveModels.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class LeaveRepository {
    private static final String FROM = """
            FROM leave_requests r
            JOIN employees e ON e.id = r.employee_id
            JOIN leave_types t ON t.id = r.leave_type_id
            JOIN approval_workflows w ON w.id = r.workflow_id
            LEFT JOIN leave_request_steps s ON s.leave_request_id = r.id AND s.status = 'PENDING'
            """;
    private static final String SELECT = """
            SELECT r.*, e.first_name || ' ' || e.last_name AS employee_name, t.name AS type_name,
                   s.id AS step_id, s.step_name, w.version AS workflow_version
            """;
    private static final RowMapper<Request> REQUEST_MAPPER = (rs, row) -> new Request(
            rs.getLong("id"), rs.getLong("employee_id"), rs.getString("employee_name"),
            rs.getLong("leave_type_id"), rs.getString("type_name"), rs.getObject("start_date", LocalDate.class),
            rs.getObject("end_date", LocalDate.class), rs.getInt("working_days"), rs.getString("reason"),
            LeaveStatus.valueOf(rs.getString("status")), rs.getObject("step_id", Long.class),
            rs.getString("step_name"), rs.getTimestamp("created_at").toInstant(),
            rs.getLong("workflow_id"), rs.getInt("workflow_version"));

    private final NamedParameterJdbcTemplate jdbc;

    public List<Balance> balances(Long employee, int year) {
        return jdbc.getJdbcTemplate().query("""
                SELECT t.id, t.code, t.name, t.is_active,
                       coalesce(b.allocated_days, t.annual_days) AS allocated,
                       coalesce(b.reserved_days, 0) AS reserved, coalesce(b.consumed_days, 0) AS consumed,
                       coalesce(b.available_days, t.annual_days) AS available
                FROM leave_types t
                LEFT JOIN leave_balances b ON b.leave_type_id = t.id AND b.employee_id = ? AND b.balance_year = ?
                WHERE t.is_active OR b.id IS NOT NULL
                ORDER BY t.name, t.id
                """, (rs, row) -> new Balance(rs.getLong("id"), rs.getString("code"), rs.getString("name"),
                rs.getBoolean("is_active"), year, rs.getInt("allocated"), rs.getInt("reserved"),
                rs.getInt("consumed"), rs.getInt("available")), employee, year);
    }

    public Optional<Boolean> typeActive(Long type) {
        return jdbc.getJdbcTemplate().query("SELECT is_active FROM leave_types WHERE id = ?",
                (rs, row) -> rs.getBoolean(1), type).stream().findFirst();
    }

    public Long ensureBalance(Long employee, Long type, int year) {
        jdbc.getJdbcTemplate().update("""
                INSERT INTO leave_balances(employee_id, leave_type_id, balance_year, allocated_days)
                SELECT ?, id, ?, annual_days FROM leave_types WHERE id = ?
                ON CONFLICT (employee_id, leave_type_id, balance_year) DO NOTHING
                """, employee, year, type);
        return jdbc.getJdbcTemplate().queryForObject("""
                SELECT id FROM leave_balances WHERE employee_id = ? AND leave_type_id = ? AND balance_year = ?
                """, Long.class, employee, type, year);
    }

    public boolean allocate(Long balance, int days) {
        return jdbc.getJdbcTemplate().update("""
                UPDATE leave_balances SET allocated_days = ?, version = version + 1
                WHERE id = ? AND reserved_days + consumed_days <= ?
                """, days, balance, days) == 1;
    }

    public boolean reserve(Long balance, int days) {
        return jdbc.getJdbcTemplate().update("""
                UPDATE leave_balances SET reserved_days = reserved_days + ?, version = version + 1
                WHERE id = ? AND available_days >= ?
                """, days, balance, days) == 1;
    }

    public void settle(Long request, int days, boolean approved) {
        int updated = jdbc.getJdbcTemplate().update("""
                UPDATE leave_balances b SET reserved_days = reserved_days - ?,
                    consumed_days = b.consumed_days + ?, version = b.version + 1
                FROM leave_requests r WHERE r.id = ? AND r.balance_id = b.id AND b.reserved_days >= ?
                """, days, approved ? days : 0, request, days);
        if (updated != 1) {
            throw new IllegalStateException("Leave reservation is missing");
        }
    }

    public boolean overlaps(Long employee, LocalDate start, LocalDate end) {
        return Boolean.TRUE.equals(jdbc.getJdbcTemplate().queryForObject("""
                SELECT EXISTS (SELECT 1 FROM leave_requests WHERE employee_id = ?
                AND status IN ('PENDING', 'APPROVED') AND start_date <= ? AND end_date >= ?)
                """, Boolean.class, employee, end, start));
    }

    public Long insert(Long employee, Long balance, Long workflow, Submission submission, int days) {
        return jdbc.getJdbcTemplate().queryForObject("""
                INSERT INTO leave_requests(employee_id, leave_type_id, balance_id, balance_year, workflow_id,
                                           start_date, end_date, working_days, reason)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id
                """, Long.class, employee, submission.leaveTypeId(), balance, submission.startDate().getYear(),
                workflow, submission.startDate(), submission.endDate(), days, submission.reason().strip());
    }

    public void insertStep(Long request, int order, String name, ApproverType type, Long approver) {
        jdbc.getJdbcTemplate().update("""
                INSERT INTO leave_request_steps(leave_request_id, step_order, step_name, approver_type, assigned_approver_id)
                VALUES (?, ?, ?, ?, ?)
                """, request, order, name, type.name(), approver);
    }

    public Optional<Request> find(Long id) {
        return jdbc.query(SELECT + FROM + " WHERE r.id = :id", Map.of("id", id), REQUEST_MAPPER).stream().findFirst();
    }

    public Page<Request> list(Long employee, boolean inbox, boolean hr, LeaveStatus status, Pageable page) {
        var args = new MapSqlParameterSource("employee", employee);
        String where;
        if (inbox) {
            where = """
                    WHERE r.employee_id <> :employee AND s.id IS NOT NULL
                      AND ((s.approver_type = 'DIRECT_MANAGER' AND s.assigned_approver_id = :employee)
                           OR (s.approver_type = 'HR_ADMIN' AND :hr))
                    """;
            args.addValue("hr", hr);
        } else {
            where = " WHERE r.employee_id = :employee";
        }
        if (status != null) {
            where += " AND r.status = :status";
            args.addValue("status", status.name());
        }
        Long total = jdbc.queryForObject("SELECT count(*) " + FROM + where, args, Long.class);
        args.addValue("size", page.getPageSize()).addValue("offset", page.getOffset());
        var rows = jdbc.query(SELECT + FROM + where + " ORDER BY r.created_at DESC, r.id DESC LIMIT :size OFFSET :offset",
                args, REQUEST_MAPPER);
        return new PageImpl<>(rows, page, total);
    }

    public Page<OverviewItem> overview(List<Long> reportIds, LeaveStatus status, String search, Pageable page) {
        var filters = new StringBuilder(" WHERE true");
        var args = new MapSqlParameterSource();
        if (reportIds != null) {
            filters.append(" AND r.employee_id IN (:reports)");
            args.addValue("reports", reportIds);
        }
        if (status != null) {
            filters.append(" AND r.status = :status");
            args.addValue("status", status.name());
        }
        if (!search.isBlank()) {
            filters.append("""
                     AND (strpos(lower(e.employee_id), :search) > 0
                          OR strpos(lower(e.first_name || ' ' || e.last_name), :search) > 0)
                    """);
            args.addValue("search", search.strip().toLowerCase(Locale.ROOT));
        }
        Long total = jdbc.queryForObject("SELECT count(*) " + FROM + filters, args, Long.class);
        args.addValue("size", page.getPageSize()).addValue("offset", page.getOffset());
        var rows = jdbc.query("""
                SELECT r.id, r.employee_id, e.first_name || ' ' || e.last_name AS employee_name,
                       t.name AS type_name, r.start_date, r.end_date, r.working_days, r.status, s.step_name
                """ + FROM + filters + " ORDER BY r.created_at DESC, r.id DESC LIMIT :size OFFSET :offset",
                args, (rs, row) -> new OverviewItem(rs.getLong("id"), rs.getLong("employee_id"),
                        rs.getString("employee_name"), rs.getString("type_name"),
                        rs.getObject("start_date", LocalDate.class), rs.getObject("end_date", LocalDate.class),
                        rs.getInt("working_days"), LeaveStatus.valueOf(rs.getString("status")), rs.getString("step_name")));
        return new PageImpl<>(rows, page, total);
    }

    public List<Step> steps(Long request) {
        return jdbc.getJdbcTemplate().query("""
                SELECT s.*, h.approver_id, h.comment FROM leave_request_steps s
                LEFT JOIN approval_history h ON h.request_step_id = s.id
                WHERE s.leave_request_id = ? ORDER BY s.step_order
                """, (rs, row) -> {
            var actedAt = rs.getTimestamp("acted_at");
            return new Step(rs.getLong("id"), rs.getInt("step_order"), rs.getString("step_name"),
                    ApproverType.valueOf(rs.getString("approver_type")),
                    rs.getObject("assigned_approver_id", Long.class), ApprovalStatus.valueOf(rs.getString("status")),
                    rs.getObject("approver_id", Long.class), rs.getString("comment"),
                    actedAt == null ? null : actedAt.toInstant());
        }, request);
    }

    public boolean openNext(Long request) {
        return jdbc.getJdbcTemplate().update("""
                UPDATE leave_request_steps SET status = 'PENDING'
                WHERE id = (SELECT id FROM leave_request_steps WHERE leave_request_id = ? AND status = 'WAITING'
                            ORDER BY step_order LIMIT 1)
                """, request) == 1;
    }

    public void recordDecision(Long request, Long step, Long approver, LeaveStatus status, String comment) {
        jdbc.getJdbcTemplate().update("""
                WITH action AS (
                    INSERT INTO approval_history(leave_request_id, request_step_id, approver_id, action, comment)
                    VALUES (?, ?, ?, ?, ?) RETURNING request_step_id, action, acted_at
                )
                UPDATE leave_request_steps s SET status = action.action, acted_at = action.acted_at
                FROM action WHERE s.id = action.request_step_id
                """, request, step, approver, status.name(), comment);
    }

    public void skipWaiting(Long request) {
        jdbc.getJdbcTemplate().update("""
                UPDATE leave_request_steps SET status = 'SKIPPED'
                WHERE leave_request_id = ? AND status = 'WAITING'
                """, request);
    }

    public void setStatus(Long request, LeaveStatus status) {
        jdbc.getJdbcTemplate().update("""
                UPDATE leave_requests SET status = ?, version = version + 1 WHERE id = ?
                """, status.name(), request);
    }
}