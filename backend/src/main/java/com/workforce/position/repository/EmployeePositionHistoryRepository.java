package com.workforce.position.repository;

import com.workforce.position.dto.PositionAssignmentResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class EmployeePositionHistoryRepository {
    private static final String SELECT = """
            SELECT h.*, e.employee_id AS employee_code, e.first_name || ' ' || e.last_name AS employee_name,
                   p.position_code, p.title
            FROM employee_position_history h
            JOIN employees e ON e.id = h.employee_id
            JOIN positions p ON p.id = h.position_id
            """;
    private static final RowMapper<PositionAssignmentResponse> MAPPER = (rs, row) -> {
        LocalDate end = rs.getObject("end_date", LocalDate.class);
        return new PositionAssignmentResponse(rs.getLong("id"), rs.getLong("employee_id"),
                rs.getString("employee_code"), rs.getString("employee_name"), rs.getLong("position_id"),
                rs.getString("position_code"), rs.getString("title"), rs.getObject("start_date", LocalDate.class),
                end, end == null, rs.getTimestamp("created_at").toInstant());
    };
    private final JdbcTemplate jdbc;

    public Optional<PositionAssignmentResponse> current(Long employeeId) {
        return jdbc.query(SELECT + " WHERE h.employee_id = ? AND h.end_date IS NULL", MAPPER, employeeId)
                .stream().findFirst();
    }

    public List<PositionAssignmentResponse> forEmployee(Long id) {
        return jdbc.query(SELECT + " WHERE h.employee_id = ? ORDER BY h.start_date DESC, h.id DESC", MAPPER, id);
    }

    public List<PositionAssignmentResponse> forPosition(Long id) {
        return jdbc.query(SELECT + " WHERE h.position_id = ? ORDER BY h.start_date DESC, h.id DESC", MAPPER, id);
    }

    public boolean overlaps(Long employee, Long position, LocalDate start) {
        return jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM employee_position_history
                WHERE (employee_id = ? OR position_id = ?) AND end_date > ?)
                """, Boolean.class, employee, position, start);
    }

    public PositionAssignmentResponse insert(Long employee, Long position, LocalDate start) {
        Long id = jdbc.queryForObject("""
                INSERT INTO employee_position_history(employee_id, position_id, start_date)
                VALUES (?, ?, ?) RETURNING id
                """, Long.class, employee, position, start);
        return find(id);
    }

    public PositionAssignmentResponse end(Long id, LocalDate end) {
        jdbc.update("UPDATE employee_position_history SET end_date = ? WHERE id = ?", end, id);
        return find(id);
    }

    private PositionAssignmentResponse find(Long id) {
        return jdbc.queryForObject(SELECT + " WHERE h.id = ?", MAPPER, id);
    }
}