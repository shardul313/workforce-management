package com.workforce.employee.mapper;

import com.workforce.employee.dto.EmployeeResponse;
import com.workforce.employee.entity.Employee;
import com.workforce.employee.security.EmployeeAccessService;

import lombok.RequiredArgsConstructor;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class EmployeeMapper {

    private final JdbcTemplate jdbcTemplate;
    private final EmployeeAccessService accessService;

    private record PositionInfo(
            Long id,
            String title
    ) {}

    public EmployeeResponse toResponse(Employee employee) {

        boolean showPersonalDetails =
                accessService.canViewPersonalDetails(
                        employee.getId()
                );

        List<PositionInfo> positions = jdbcTemplate.query("""
                SELECT p.id, p.title
                FROM employee_position_history h
                JOIN positions p ON p.id = h.position_id
                WHERE h.employee_id = ?
                AND h.end_date IS NULL
                """,
                (rs, rowNum) -> new PositionInfo(
                        rs.getLong("id"),
                        rs.getString("title")
                ),
                employee.getId()
        );

        PositionInfo position = positions.isEmpty()
                ? null
                : positions.get(0);

        Employee manager = employee.getManager();

        return new EmployeeResponse(
                employee.getId(),
                employee.getEmployeeId(),
                employee.getFirstName(),
                employee.getLastName(),
                employee.getEmail(),

                showPersonalDetails
                        ? employee.getPhoneNumber() : null,

                showPersonalDetails
                        ? employee.getAddress() : null,

                employee.getDateOfJoining(),

                employee.getDepartment().getId(),
                employee.getDepartment().getDepartmentName(),

                position != null ? position.id() : null,
                position != null ? position.title() : null,

                manager != null ? manager.getId() : null,

                manager != null
                        ? manager.getFirstName() + " "
                            + manager.getLastName()
                        : null,

                employee.getEmploymentStatus(),
                employee.getVersion(),
                employee.getCreatedAt(),
                employee.getUpdatedAt()
        );
    }
}