package com.workforce.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnProperty(
        name = "app.seed.enabled",
        havingValue = "true"
)
public class DataSeeder implements CommandLineRunner {

    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;
    private final String seedPassword;

    public DataSeeder(
            JdbcTemplate jdbcTemplate,
            PasswordEncoder passwordEncoder,
            @Value("${app.seed.password}") String seedPassword
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
        this.seedPassword = seedPassword;
    }

    @Override
    @Transactional
    public void run(String... args) {

        if (seedPassword.isBlank()) {
            throw new IllegalStateException(
                    "SEED_PASSWORD must be configured"
            );
        }

        createDepartment("HR", "Human Resources");
        createDepartment("IT", "Information Technology");

        createEmployee(
                "EMP001", "HR", "Administrator",
                "hradmin@example.com", "HR", null
        );

        createEmployee(
                "EMP002", "Senior", "Manager",
                "manager1@example.com", "IT", "EMP001"
        );

        createEmployee(
                "EMP003", "Team", "Manager",
                "manager2@example.com", "IT", "EMP002"
        );

        createEmployee(
                "EMP004", "Rahul", "Sharma",
                "employee1@example.com", "IT", "EMP003"
        );

        createEmployee(
                "EMP005", "Neha", "Singh",
                "employee2@example.com", "IT", "EMP003"
        );

        createEmployee(
                "EMP006", "Amit", "Kumar",
                "employee3@example.com", "IT", "EMP002"
        );

        createUser("EMP001", "hradmin", "HR_ADMIN");
        createUser("EMP002", "manager1", "MANAGER");
        createUser("EMP003", "manager2", "MANAGER");
        createUser("EMP004", "employee1", "EMPLOYEE");
        createUser("EMP005", "employee2", "EMPLOYEE");
        createUser("EMP006", "employee3", "EMPLOYEE");

        initializeLeaveBalances();
    }

    private void createDepartment(
            String code,
            String name
    ) {

        jdbcTemplate.update(
                """
                INSERT INTO public.departments (
                    department_code,
                    department_name
                )
                VALUES (?, ?)
                ON CONFLICT (department_code) DO NOTHING
                """,
                code,
                name
        );
    }

    private void createEmployee(
            String employeeCode,
            String firstName,
            String lastName,
            String email,
            String departmentCode,
            String managerCode
    ) {

        jdbcTemplate.update(
                """
                INSERT INTO public.employees (
                    employee_id,
                    first_name,
                    last_name,
                    email,
                    date_of_joining,
                    department_id,
                    manager_id,
                    employment_status
                )
                VALUES (
                    ?, ?, ?, ?,
                    CURRENT_DATE,
                    (
                        SELECT id
                        FROM public.departments
                        WHERE department_code = ?
                    ),
                    (
                        SELECT id
                        FROM public.employees
                        WHERE employee_id = ?
                    ),
                    'ACTIVE'
                )
                ON CONFLICT (employee_id) DO NOTHING
                """,
                employeeCode,
                firstName,
                lastName,
                email,
                departmentCode,
                managerCode
        );
    }

    private void createUser(
            String employeeCode,
            String username,
            String role
    ) {

        int inserted = jdbcTemplate.update(
                """
                INSERT INTO public.users (
                    employee_id,
                    username,
                    password_hash
                )
                SELECT id, ?, ?
                FROM public.employees
                WHERE employee_id = ?
                ON CONFLICT DO NOTHING
                """,
                username,
                passwordEncoder.encode(seedPassword),
                employeeCode
        );

        if (inserted == 1) {

            jdbcTemplate.update(
                    """
                    INSERT INTO public.user_roles (
                        user_id,
                        role_id
                    )
                    SELECT u.id, r.id
                    FROM public.users u
                    CROSS JOIN public.roles r
                    WHERE u.username = ?
                    AND r.role_name = ?
                    ON CONFLICT DO NOTHING
                    """,
                    username,
                    role
            );
        }
    }

    private void initializeLeaveBalances() {

        jdbcTemplate.update(
                """
                INSERT INTO public.leave_balances (
                    employee_id,
                    leave_type_id,
                    balance_year,
                    allocated_days
                )
                SELECT
                    e.id,
                    lt.id,
                    EXTRACT(YEAR FROM CURRENT_DATE)::INTEGER,
                    lt.annual_days
                FROM public.employees e
                CROSS JOIN public.leave_types lt
                WHERE e.employment_status = 'ACTIVE'
                AND lt.is_active = TRUE
                ON CONFLICT (
                    employee_id,
                    leave_type_id,
                    balance_year
                )
                DO NOTHING
                """
        );
    }
}