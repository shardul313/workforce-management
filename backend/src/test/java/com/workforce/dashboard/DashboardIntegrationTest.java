package com.workforce.dashboard;

import com.jayway.jsonpath.JsonPath;
import com.workforce.config.BaseIntegrationTest;
import com.workforce.dashboard.repository.DashboardRepository;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class DashboardIntegrationTest extends BaseIntegrationTest {
    private static final String API = "/api/v1/dashboard";

    @Autowired
    private DashboardRepository repository;

    private String prefix;
    private Long department;
    private Long type;
    private Long workflow;

    @BeforeEach
    void setUp() {
        prefix = "DASH_" + UUID.randomUUID().toString().substring(0, 8).toUpperCase() + "_";
        department = jdbcTemplate.queryForObject("""
                INSERT INTO departments(department_code, department_name) VALUES (?, ?) RETURNING id
                """, Long.class, prefix + "DEPT", prefix + "Department");
        type = jdbcTemplate.queryForObject("SELECT id FROM leave_types WHERE code = 'CASUAL'", Long.class);
        workflow = jdbcTemplate.queryForObject("SELECT id FROM approval_workflows WHERE is_active AND workflow_code = 'DEFAULT_LEAVE'", Long.class);
    }

    @AfterEach
    void removeFixtures() {
        if (prefix == null) {
            return;
        }
        String employees = "SELECT id FROM employees WHERE starts_with(employee_id, ?)";
        String accounts = "SELECT id FROM users WHERE employee_id IN (" + employees + ")";
        String requests = "SELECT id FROM leave_requests WHERE employee_id IN (" + employees + ")";
        jdbcTemplate.update("DELETE FROM import_jobs WHERE uploaded_by IN (" + accounts + ")", prefix);
        jdbcTemplate.update("DELETE FROM leave_request_steps WHERE leave_request_id IN (" + requests + ")", prefix);
        jdbcTemplate.update("DELETE FROM leave_requests WHERE employee_id IN (" + employees + ")", prefix);
        jdbcTemplate.update("DELETE FROM leave_balances WHERE employee_id IN (" + employees + ")", prefix);
        jdbcTemplate.update("DELETE FROM employee_position_history WHERE employee_id IN (" + employees + ")", prefix);
        jdbcTemplate.update("DELETE FROM positions WHERE starts_with(position_code, ?)", prefix);
        jdbcTemplate.update("DELETE FROM user_roles WHERE user_id IN (" + accounts + ")", prefix);
        jdbcTemplate.update("DELETE FROM users WHERE employee_id IN (" + employees + ")", prefix);
        jdbcTemplate.update("UPDATE employees SET manager_id = NULL WHERE starts_with(employee_id, ?)", prefix);
        jdbcTemplate.update("DELETE FROM employees WHERE starts_with(employee_id, ?)", prefix);
        jdbcTemplate.update("DELETE FROM departments WHERE id = ?", department);
    }

    @Test
    void requiresAuthentication() throws Exception {
        mockMvc.perform(get(API)).andExpect(status().isUnauthorized());
    }

    @Test
    void employeeSeesOwnPositionBalancesAndRequestsWithoutSensitiveFields() throws Exception {
        Person actor = person("EMP", null, "EMPLOYEE");
        Person other = person("OTHER", null, "EMPLOYEE");
        Long position = position("ASSIGNED", true);
        jdbcTemplate.update("""
                INSERT INTO employee_position_history(employee_id, position_id, start_date) VALUES (?, ?, ?)
                """, actor.employee(), position, LocalDate.now());
        Long ownRequest = leave(actor.employee(), LocalDate.now(), "PENDING", null);
        Long otherRequest = leave(other.employee(), LocalDate.now(), "PENDING", null);

        read(login(actor.username())).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.scope").value("PERSONAL"))
                .andExpect(jsonPath("$.data.profile.employeeName").value("EMP Dashboard"))
                .andExpect(jsonPath("$.data.profile.departmentName").value(prefix + "Department"))
                .andExpect(jsonPath("$.data.profile.positionTitle").value("ASSIGNED position"))
                .andExpect(jsonPath("$.data.balances[?(@.code == 'CASUAL')].reservedDays").value(contains(1)))
                .andExpect(jsonPath("$.data.recentLeave.length()").value(1))
                .andExpect(jsonPath("$.data.recentLeave[0].id").value(ownRequest))
                .andExpect(jsonPath("$.data.recentLeave[?(@.id == " + otherRequest + ")]").isEmpty())
                .andExpect(jsonPath("$.data.recentLeave[0].reason").doesNotExist())
                .andExpect(jsonPath("$.data.organization").doesNotExist())
                .andExpect(jsonPath("$.data.team").doesNotExist())
                .andExpect(jsonPath("$.data.approvals").doesNotExist())
                .andExpect(jsonPath("$.data.adminActivity").doesNotExist());
    }

    @Test
    void showsAnEmptyManagerTeamAndApprovalQueue() throws Exception {
        Person manager = person("EMPTY", null, "MANAGER");
        read(login(manager.username())).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.scope").value("TEAM"))
                .andExpect(jsonPath("$.data.team.activeReports").value(0))
                .andExpect(jsonPath("$.data.approvals.pendingCount").value(0))
                .andExpect(jsonPath("$.data.approvals.recent").isEmpty())
                .andExpect(jsonPath("$.data.recentLeave").isEmpty());
    }

    @Test
    void managerSeesActiveDirectAndIndirectReportsAndOnlyAssignedApprovals() throws Exception {
        Person manager = person("MANAGER", null, "MANAGER");
        Person direct = person("DIRECT", manager.employee(), "MANAGER");
        Person indirect = person("INDIRECT", direct.employee(), "EMPLOYEE");
        Person inactive = person("INACTIVE", manager.employee(), null);
        jdbcTemplate.update("UPDATE employees SET employment_status='INACTIVE' WHERE id = ?", inactive.employee());
        Person outside = person("OUTSIDE", null, "EMPLOYEE");

        LocalDate today = LocalDate.now();
        Long actionable = leave(direct.employee(), today, "PENDING", manager.employee());
        Long unrelated = leave(outside.employee(), today, "PENDING", null);
        leave(indirect.employee(), today, "APPROVED", null);
        long expectedOnLeave = today.getDayOfWeek() == DayOfWeek.SATURDAY || today.getDayOfWeek() == DayOfWeek.SUNDAY ? 0 : 1;

        read(login(manager.username())).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.scope").value("TEAM"))
                .andExpect(jsonPath("$.data.team.activeReports").value(2))
                .andExpect(jsonPath("$.data.team.directReports").value(1))
                .andExpect(jsonPath("$.data.team.onLeaveToday").value(expectedOnLeave))
                .andExpect(jsonPath("$.data.approvals.pendingCount").value(1))
                .andExpect(jsonPath("$.data.approvals.recent[0].id").value(actionable))
                .andExpect(jsonPath("$.data.approvals.recent[0].reason").doesNotExist())
                .andExpect(jsonPath("$.data.approvals.recent[?(@.id == " + unrelated + ")]").isEmpty())
                .andExpect(jsonPath("$.data.organization").doesNotExist())
                .andExpect(jsonPath("$.data.adminActivity").doesNotExist());
    }

    @Test
    void onLeaveCountsApprovedTeamMembersOnlyOnWeekdays() {
        Person manager = person("LEAD", null, "MANAGER");
        Person approved = person("APPROVED", manager.employee(), null);
        Person pending = person("PENDING", manager.employee(), null);
        LocalDate friday = LocalDate.of(2026, 6, 5);
        LocalDate saturday = friday.plusDays(1);
        leave(approved.employee(), friday, "APPROVED", null);
        jdbcTemplate.update("UPDATE leave_requests SET end_date = ? WHERE employee_id = ?", saturday, approved.employee());
        leave(pending.employee(), friday, "PENDING", manager.employee());
        var reports = List.of(approved.employee(), pending.employee());
        assertEquals(1, repository.team(manager.employee(), reports, friday).onLeaveToday());
        assertEquals(0, repository.team(manager.employee(), reports, saturday).onLeaveToday());
    }

    @Test
    void hrSeesOrganizationMetricsAndOnlyOwnImports() throws Exception {
        long baselineActive = count("SELECT count(*) FROM employees WHERE employment_status = 'ACTIVE'");
        long baselineFilled = count("""
                SELECT count(*) FROM positions p JOIN employee_position_history h ON h.position_id=p.id
                WHERE p.is_active AND h.end_date IS NULL
                """);
        long baselineVacant = count("SELECT count(*) FROM vacant_positions");
        Person hr = person("HR", null, "HR_ADMIN");
        Person otherHr = person("OTHERHR", null, "HR_ADMIN");
        Person employee = person("WORKER", null, "EMPLOYEE");
        Long filled = position("FILLED", true);
        position("VACANT", true);
        position("INACTIVE", false);
        jdbcTemplate.update("""
                INSERT INTO employee_position_history(employee_id, position_id, start_date) VALUES (?, ?, ?)
                """, employee.employee(), filled, LocalDate.now());
        Long ownJob = job(hr.user(), "my-import.csv");
        Long hiddenJob = job(otherHr.user(), "other-import.csv");
        Long actionable = leave(employee.employee(), LocalDate.now(), "PENDING", null);
        Long ownLeave = leave(hr.employee(), LocalDate.now(), "PENDING", null);

        read(login(hr.username())).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.scope").value("ORGANIZATION"))
                .andExpect(jsonPath("$.data.organization.activeEmployees").value(baselineActive + 3))
                .andExpect(jsonPath("$.data.organization.activeDepartments").value(
                        count("SELECT count(*) FROM departments WHERE is_active")))
                .andExpect(jsonPath("$.data.organization.filledPositions").value(baselineFilled + 1))
                .andExpect(jsonPath("$.data.organization.vacantPositions").value(baselineVacant + 1))
                .andExpect(jsonPath("$.data.organization.departmentHeadcount.length()").value(lessThanOrEqualTo(6)))
                .andExpect(jsonPath("$.data.adminActivity.activeWorkflow.version").value(greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.data.adminActivity.recentImports[0].id").value(ownJob))
                .andExpect(jsonPath("$.data.adminActivity.recentImports[?(@.id == " + hiddenJob + ")]").isEmpty())
                .andExpect(jsonPath("$.data.approvals.recent[?(@.id == " + actionable + ")]").isNotEmpty())
                .andExpect(jsonPath("$.data.approvals.recent[?(@.id == " + ownLeave + ")]").isEmpty())
                .andExpect(jsonPath("$.data.team").doesNotExist());
    }

    private record Person(Long employee, Long user, String username) {}

    private Person person(String suffix, Long manager, String role) {
        String code = prefix + suffix;
        Long employee = jdbcTemplate.queryForObject("""
                INSERT INTO employees(employee_id, first_name, last_name, email, date_of_joining, department_id, manager_id)
                VALUES (?, ?, 'Dashboard', ?, ?, ?, ?) RETURNING id
                """, Long.class, code, suffix, code + "@example.com", LocalDate.of(2025, 1, 1), department, manager);
        if (role == null) {
            return new Person(employee, null, code);
        }
        Long user = jdbcTemplate.queryForObject("""
                INSERT INTO users(employee_id, username, password_hash)
                SELECT ?, ?, password_hash FROM users WHERE username = 'employee1' RETURNING id
                """, Long.class, employee, code);
        jdbcTemplate.update("INSERT INTO user_roles(user_id, role_id) SELECT ?, id FROM roles WHERE role_name = ?", user, role);
        return new Person(employee, user, code);
    }

    private Long leave(Long employee, LocalDate date, String status, Long approver) {
        boolean pending = status.equals("PENDING");
        Long balance = jdbcTemplate.queryForObject("""
                INSERT INTO leave_balances(employee_id, leave_type_id, balance_year, allocated_days, reserved_days, consumed_days)
                VALUES (?, ?, ?, 20, ?, ?) RETURNING id
                """, Long.class, employee, type, date.getYear(), pending ? 1 : 0, pending ? 0 : 1);
        Long request = jdbcTemplate.queryForObject("""
                INSERT INTO leave_requests(employee_id, leave_type_id, balance_id, balance_year, workflow_id,
                                           start_date, end_date, working_days, reason, status)
                VALUES (?, ?, ?, ?, ?, ?, ?, 1, 'Private leave reason', ?) RETURNING id
                """, Long.class, employee, type, balance, date.getYear(), workflow, date, date, status);
        if (pending) {
            jdbcTemplate.update("""
                    INSERT INTO leave_request_steps(leave_request_id, step_order, step_name, approver_type,
                                                    assigned_approver_id, status)
                    VALUES (?, 1, 'Dashboard review', ?, ?, 'PENDING')
                    """, request, approver == null ? "HR_ADMIN" : "DIRECT_MANAGER", approver);
        }
        return request;
    }

    private Long position(String suffix, boolean active) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO positions(position_code, title, department_id, is_active)
                VALUES (?, ?, ?, ?) RETURNING id
                """, Long.class, prefix + suffix, suffix + " position", department, active);
    }

    private Long job(Long user, String filename) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO import_jobs(uploaded_by, original_filename, storage_key, status, total_rows, successful_rows)
                VALUES (?, ?, ?, 'COMPLETED', 1, 1) RETURNING id
                """, Long.class, user, filename, UUID.randomUUID().toString());
    }

    private long count(String sql) {
        return jdbcTemplate.queryForObject(sql, Long.class);
    }

    private String login(String username) throws Exception {
        return JsonPath.read(mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"username":"%s","password":"12345678"}
                        """.formatted(username))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),
                "$.accessToken");
    }

    private ResultActions read(String token) throws Exception {
        return mockMvc.perform(get(API).header("Authorization", "Bearer " + token));
    }
}