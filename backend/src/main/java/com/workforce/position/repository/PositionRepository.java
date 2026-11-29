package com.workforce.position.repository;

import com.workforce.position.dto.PositionResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.*;

@Repository
@RequiredArgsConstructor
public class PositionRepository {
    private static final String SOURCE = """
            FROM positions p
            JOIN departments d ON d.id = p.department_id
            LEFT JOIN positions parent ON parent.id = p.reporting_position_id
            LEFT JOIN employee_position_history h ON h.position_id = p.id AND h.end_date IS NULL
            LEFT JOIN employees e ON e.id = h.employee_id
            """;
    private static final String SELECT = """
            SELECT p.*, d.department_name, parent.title AS parent_title, h.employee_id AS assignee_id,
                   e.first_name || ' ' || e.last_name AS assignee_name
            """;
    private static final RowMapper<PositionResponse> MAPPER = (rs, row) -> {
        Long assignee = rs.getObject("assignee_id", Long.class);
        return new PositionResponse(rs.getLong("id"), rs.getString("position_code"), rs.getString("title"),
                rs.getString("description"), rs.getLong("department_id"), rs.getString("department_name"),
                rs.getObject("reporting_position_id", Long.class), rs.getString("parent_title"),
                rs.getBoolean("is_active"), assignee == null, assignee, rs.getString("assignee_name"),
                rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant());
    };

    private final NamedParameterJdbcTemplate jdbc;

    public Optional<PositionResponse> find(Long id) {
        return jdbc.query(SELECT + SOURCE + " WHERE p.id = :id", Map.of("id", id), MAPPER)
                .stream().findFirst();
    }

    public Page<PositionResponse> search(String search, Long department, Boolean active, Boolean vacant,
            List<Long> employeeIds, Pageable pageable) {
        StringBuilder filter = new StringBuilder(" WHERE true");
        MapSqlParameterSource args = new MapSqlParameterSource();
        if (!search.isBlank()) {
            filter.append(" AND (strpos(lower(p.position_code), :search) > 0 OR strpos(lower(p.title), :search) > 0)");
            args.addValue("search", search.strip().toLowerCase(Locale.ROOT));
        }
        if (department != null) {
            filter.append(" AND p.department_id = :department");
            args.addValue("department", department);
        }
        if (active != null) {
            filter.append(" AND p.is_active = :active");
            args.addValue("active", active);
        }
        if (vacant != null) {
            filter.append(vacant ? " AND h.id IS NULL" : " AND h.id IS NOT NULL");
        }
        if (employeeIds != null) {
            filter.append(" AND h.employee_id IN (:employees)");
            args.addValue("employees", employeeIds);
        }
        long total = Objects.requireNonNull(jdbc.queryForObject("SELECT count(*) " + SOURCE + filter, args, Long.class));
        StringJoiner orderBy = new StringJoiner(", ");
        for (Sort.Order order : pageable.getSort()) {
            String column = switch (order.getProperty()) {
                case "positionCode" -> "position_code";
                case "title" -> "title";
                case "createdAt" -> "created_at";
                case "updatedAt" -> "updated_at";
                default -> "id";
            };
            orderBy.add("p." + column + " " + order.getDirection().name());
        }
        orderBy.add("p.id");
        args.addValue("limit", pageable.getPageSize()).addValue("offset", pageable.getOffset());
        var rows = jdbc.query(SELECT + SOURCE + filter + " ORDER BY " + orderBy + " LIMIT :limit OFFSET :offset",
                args, MAPPER);
        return new PageImpl<>(rows, pageable, total);
    }

    public boolean codeExists(String code) {
        return jdbc.getJdbcTemplate().queryForObject(
                "SELECT EXISTS (SELECT 1 FROM positions WHERE lower(position_code) = lower(?))", Boolean.class, code);
    }

    public Long insert(String code, String title, String description, Long department, Long parent) {
        return jdbc.getJdbcTemplate().queryForObject("""
                INSERT INTO positions(position_code, title, description, department_id, reporting_position_id)
                VALUES (?, ?, ?, ?, ?) RETURNING id
                """, Long.class, code, title, description, department, parent);
    }

    public void update(Long id, String title, String description, Long department, Long parent) {
        jdbc.getJdbcTemplate().update("""
                UPDATE positions SET title = ?, description = ?, department_id = ?, reporting_position_id = ?,
                    updated_at = now() WHERE id = ?
                """, title, description, department, parent, id);
    }

    public boolean wouldCreateCycle(Long id, Long parent) {
        return jdbc.getJdbcTemplate().queryForObject("""
                WITH RECURSIVE ancestors(id, parent_id) AS (
                    SELECT id, reporting_position_id FROM positions WHERE id = ?
                    UNION
                    SELECT p.id, p.reporting_position_id FROM positions p JOIN ancestors a ON p.id = a.parent_id
                )
                SELECT EXISTS (SELECT 1 FROM ancestors WHERE id = ?)
                """, Boolean.class, parent, id);
    }

    public boolean hasActiveReports(Long id) {
        return jdbc.getJdbcTemplate().queryForObject("""
                SELECT EXISTS (SELECT 1 FROM positions WHERE reporting_position_id = ? AND is_active)
                """, Boolean.class, id);
    }

    public void setActive(Long id, boolean active) {
        jdbc.getJdbcTemplate().update("UPDATE positions SET is_active = ?, updated_at = now() WHERE id = ? AND is_active <> ?",
                active, id, active);
    }
}