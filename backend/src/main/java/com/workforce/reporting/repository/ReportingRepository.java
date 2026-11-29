package com.workforce.reporting.repository;

import com.workforce.common.enums.EmploymentStatus;
import com.workforce.reporting.dto.ReportingEmployeeResponse;

import lombok.RequiredArgsConstructor;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class ReportingRepository {

    private final JdbcTemplate jdbcTemplate;

    private static final String BASE_SELECT = """
            SELECT
                e.id,
                e.employee_id,
                e.first_name,
                e.last_name,
                e.department_id,
                d.department_name,
                p.title AS position_title,
                e.manager_id,
                e.employment_status,
                e.version
            """;

    private static final String BASE_FROM = """
            FROM employees e
            JOIN departments d
                ON d.id = e.department_id
            LEFT JOIN employee_position_history h
                ON h.employee_id = e.id
                AND h.end_date IS NULL
            LEFT JOIN positions p
                ON p.id = h.position_id
            """;

    private static final RowMapper<ReportingEmployeeResponse>
            ROW_MAPPER = (rs, rowNum) ->

            new ReportingEmployeeResponse(
                    rs.getLong("id"),
                    rs.getString("employee_id"),
                    rs.getString("first_name"),
                    rs.getString("last_name"),
                    rs.getLong("department_id"),
                    rs.getString("department_name"),
                    rs.getString("position_title"),
                    rs.getObject("manager_id", Long.class),
                    EmploymentStatus.valueOf(
                            rs.getString("employment_status")
                    ),
                    rs.getLong("version"),
                    rs.getInt("level")
            );

    public Optional<ReportingEmployeeResponse> findEmployee(
            Long employeeId
    ) {

        String sql = BASE_SELECT
                + ", 0 AS level\n"
                + BASE_FROM
                + " WHERE e.id = ?";

        return jdbcTemplate.query(
                sql,
                ROW_MAPPER,
                employeeId
        ).stream().findFirst();
    }

    public List<ReportingEmployeeResponse> findDirectReports(
            Long employeeId
    ) {

        String sql = BASE_SELECT
                + ", 1 AS level\n"
                + BASE_FROM
                + """
                    WHERE e.manager_id = ?
                    ORDER BY e.first_name, e.last_name, e.id
                    """;

        return jdbcTemplate.query(
                sql,
                ROW_MAPPER,
                employeeId
        );
    }

    public List<ReportingEmployeeResponse> findAllReports(
            Long employeeId
    ) {

        String sql = """
                WITH RECURSIVE hierarchy AS (

                    SELECT
                        id,
                        manager_id,
                        0 AS level,
                        ARRAY[id] AS path
                    FROM employees
                    WHERE id = ?

                    UNION ALL

                    SELECT
                        e.id,
                        e.manager_id,
                        h.level + 1,
                        h.path || e.id
                    FROM employees e
                    JOIN hierarchy h
                        ON e.manager_id = h.id
                    WHERE NOT (e.id = ANY(h.path))
                )
                """
                + BASE_SELECT
                + ", hierarchy.level AS level\n"
                + BASE_FROM
                + """
                    JOIN hierarchy
                        ON hierarchy.id = e.id
                    WHERE hierarchy.level > 0
                    ORDER BY
                        hierarchy.level,
                        e.first_name,
                        e.last_name,
                        e.id
                    """;

        return jdbcTemplate.query(
                sql,
                ROW_MAPPER,
                employeeId
        );
    }

    public List<ReportingEmployeeResponse> findIndirectReports(
            Long employeeId
    ) {

        return findAllReports(employeeId)
                .stream()
                .filter(employee -> employee.level() > 1)
                .toList();
    }

    public List<ReportingEmployeeResponse> findReportingChain(
            Long employeeId
    ) {

        String sql = """
                WITH RECURSIVE hierarchy AS (

                    SELECT
                        id,
                        manager_id,
                        0 AS level,
                        ARRAY[id] AS path
                    FROM employees
                    WHERE id = ?

                    UNION ALL

                    SELECT
                        e.id,
                        e.manager_id,
                        h.level + 1,
                        h.path || e.id
                    FROM employees e
                    JOIN hierarchy h
                        ON e.id = h.manager_id
                    WHERE NOT (e.id = ANY(h.path))
                )
                """
                + BASE_SELECT
                + ", hierarchy.level AS level\n"
                + BASE_FROM
                + """
                    JOIN hierarchy
                        ON hierarchy.id = e.id
                    WHERE hierarchy.level > 0
                    ORDER BY hierarchy.level
                    """;

        return jdbcTemplate.query(
                sql,
                ROW_MAPPER,
                employeeId
        );
    }

    public List<ReportingEmployeeResponse> findOrganization() {

        String sql = """
                WITH RECURSIVE hierarchy AS (

                    SELECT
                        id,
                        manager_id,
                        0 AS level,
                        ARRAY[id] AS path
                    FROM employees
                    WHERE manager_id IS NULL

                    UNION ALL

                    SELECT
                        e.id,
                        e.manager_id,
                        h.level + 1,
                        h.path || e.id
                    FROM employees e
                    JOIN hierarchy h
                        ON e.manager_id = h.id
                    WHERE NOT (e.id = ANY(h.path))
                )
                """
                + BASE_SELECT
                + ", hierarchy.level AS level\n"
                + BASE_FROM
                + """
                    JOIN hierarchy
                        ON hierarchy.id = e.id
                    ORDER BY
                        hierarchy.level,
                        e.first_name,
                        e.last_name,
                        e.id
                    """;

        return jdbcTemplate.query(sql, ROW_MAPPER);
    }

    public boolean isEligibleManager(Long employeeId) {

        Boolean result = jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1
                    FROM employees e
                    JOIN users u
                        ON u.employee_id = e.id
                    JOIN user_roles ur
                        ON ur.user_id = u.id
                    JOIN roles r
                        ON r.id = ur.role_id
                    WHERE e.id = ?
                    AND e.employment_status = 'ACTIVE'
                    AND u.is_enabled = TRUE
                    AND r.role_name IN (
                        'MANAGER',
                        'HR_ADMIN'
                    )
                )
                """,
                Boolean.class,
                employeeId
        );

        return Boolean.TRUE.equals(result);
    }

    public List<ReportingEmployeeResponse> findEligibleManagers(
            Long employeeId
    ) {

        String sql = """
                WITH RECURSIVE descendants(id) AS (

                    SELECT id
                    FROM employees
                    WHERE id = ?

                    UNION

                    SELECT e.id
                    FROM employees e
                    JOIN descendants d
                        ON e.manager_id = d.id
                )
                """
                + BASE_SELECT
                + ", 0 AS level\n"
                + BASE_FROM
                + """
                    WHERE e.employment_status = 'ACTIVE'

                    AND NOT EXISTS (
                        SELECT 1
                        FROM descendants
                        WHERE descendants.id = e.id
                    )

                    AND EXISTS (
                        SELECT 1
                        FROM users u
                        JOIN user_roles ur
                            ON ur.user_id = u.id
                        JOIN roles r
                            ON r.id = ur.role_id
                        WHERE u.employee_id = e.id
                        AND u.is_enabled = TRUE
                        AND r.role_name IN (
                            'MANAGER',
                            'HR_ADMIN'
                        )
                    )

                    ORDER BY
                        e.first_name,
                        e.last_name,
                        e.id
                    """;

        return jdbcTemplate.query(
                sql,
                ROW_MAPPER,
                employeeId
        );
    }

    public void lockOrganization() {

        jdbcTemplate.execute(
                "SELECT pg_advisory_xact_lock(71001)"
        );
    }
}