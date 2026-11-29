package com.workforce.dashboard.repository;

import com.workforce.dashboard.dto.DashboardModels.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class DashboardRepository {
    private final JdbcTemplate jdbc;

    public Optional<Profile> profile(Long employeeId) {
        return jdbc.query("""
                SELECT e.first_name || ' ' || e.last_name, d.department_name, p.title
                FROM employees e
                JOIN departments d ON d.id = e.department_id
                LEFT JOIN employee_position_history h ON h.employee_id = e.id AND h.end_date IS NULL
                LEFT JOIN positions p ON p.id = h.position_id
                WHERE e.id = ?
                """, (rs, row) -> new Profile(rs.getString(1), rs.getString(2), rs.getString(3)), employeeId)
                .stream().findFirst();
    }

    public Organization organization() {
        List<DepartmentHeadcount> departments = jdbc.query("""
                SELECT d.id, d.department_name, count(e.id) AS headcount
                FROM departments d
                LEFT JOIN employees e ON e.department_id = d.id AND e.employment_status = 'ACTIVE'
                WHERE d.is_active
                GROUP BY d.id
                ORDER BY headcount DESC, d.department_name, d.id LIMIT 6
                """, (rs, row) -> new DepartmentHeadcount(rs.getLong(1), rs.getString(2), rs.getLong(3)));

        return jdbc.queryForObject("""
                SELECT
                    (SELECT count(*) FROM employees WHERE employment_status = 'ACTIVE') AS employee_count,
                    (SELECT count(*) FROM departments WHERE is_active) AS department_count,
                    count(*) FILTER (WHERE h.id IS NOT NULL) AS filled,
                    count(*) FILTER (WHERE h.id IS NULL) AS vacant
                FROM positions p
                LEFT JOIN employee_position_history h ON h.position_id = p.id AND h.end_date IS NULL
                WHERE p.is_active
                """, (rs, row) -> new Organization(rs.getLong(1), rs.getLong(2), rs.getLong(3),
                rs.getLong(4), departments));
    }

    public Team team(Long managerId, List<Long> reports, LocalDate date) {
        if (reports.isEmpty()) {
            return new Team(0, 0, 0);
        }

        boolean weekday = date.getDayOfWeek() != DayOfWeek.SATURDAY && date.getDayOfWeek() != DayOfWeek.SUNDAY;
        return jdbc.query(connection -> {
            var statement = connection.prepareStatement("""
                    SELECT count(*) AS active_reports,
                           count(*) FILTER (WHERE e.manager_id = ?) AS direct_reports,
                           count(*) FILTER (WHERE ? AND EXISTS (
                               SELECT 1 FROM leave_requests r
                               WHERE r.employee_id = e.id AND r.status = 'APPROVED'
                                   AND ? BETWEEN r.start_date AND r.end_date
                           )) AS on_leave_today
                    FROM employees e
                    WHERE e.employment_status = 'ACTIVE' AND e.id = ANY (?)
                    """);
            statement.setLong(1, managerId);
            statement.setBoolean(2, weekday);
            statement.setObject(3, date);
            statement.setArray(4, connection.createArrayOf("bigint", reports.toArray(Long[]::new)));
            return statement;
        }, (rs, row) -> new Team(rs.getLong(1), rs.getLong(2), rs.getLong(3))).get(0);
    }
}