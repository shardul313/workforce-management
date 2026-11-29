package com.workforce.employee;

import com.jayway.jsonpath.JsonPath;
import com.workforce.config.BaseIntegrationTest;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class EmployeeIntegrationTest extends BaseIntegrationTest {

    private static final String BASE_URL =
            "/api/v1/employees";

    private static final String TEST_PASSWORD =
            "12345678";

    private String hrToken;
    private String manager1Token;
    private String manager2Token;
    private String employeeToken;

    private Long hrId;
    //private Long manager1Id;
    private Long manager2Id;
    private Long employee1Id;
    private Long employee3Id;
    private Long departmentId;

    @BeforeEach
    void setUp() throws Exception {

        hrToken = login("hradmin");
        manager1Token = login("manager1");
        manager2Token = login("manager2");
        employeeToken = login("employee1");

        hrId = findEmployeeId("EMP001");
        //manager1Id = findEmployeeId("EMP002");
        manager2Id = findEmployeeId("EMP003");
        employee1Id = findEmployeeId("EMP004");
        employee3Id = findEmployeeId("EMP006");

        departmentId = jdbcTemplate.queryForObject("""
                SELECT department_id
                FROM employees
                WHERE id = ?
                """, Long.class, employee1Id);
    }

    private String login(String username) throws Exception {

        String body = """
                {
                    "username": "%s",
                    "password": "%s"
                }
                """.formatted(username, TEST_PASSWORD);

        MvcResult result = mockMvc.perform(
                        post("/api/v1/auth/login")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body)
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").exists())
                .andReturn();

        return JsonPath.read(
                result.getResponse().getContentAsString(),
                "$.accessToken"
        );
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private String uniqueCode() {

        return "EMP_TEST_" + UUID.randomUUID()
                .toString()
                .substring(0, 12)
                .toUpperCase();
    }

    private String uniqueEmail() {

        return UUID.randomUUID()
                + "@example.com";
    }

    private Long findEmployeeId(String employeeCode) {

        return jdbcTemplate.queryForObject("""
                SELECT id
                FROM employees
                WHERE employee_id = ?
                """, Long.class, employeeCode);
    }

    private Long findVersion(Long employeeId) {

        return jdbcTemplate.queryForObject("""
                SELECT version
                FROM employees
                WHERE id = ?
                """, Long.class, employeeId);
    }

    private String createBody(
            String employeeCode,
            String email,
            Long department,
            Long manager,
            Long position,
            String employmentStatus
    ) {

        return """
                {
                    "employeeId": "%s",
                    "firstName": "Test",
                    "lastName": "Employee",
                    "email": "%s",
                    "phoneNumber": "9876543210",
                    "address": "Test Address",
                    "dateOfJoining": "2026-01-01",
                    "departmentId": %s,
                    "managerId": %s,
                    "positionId": %s,
                    "employmentStatus": "%s"
                }
                """.formatted(
                employeeCode,
                email,
                department,
                manager,
                position,
                employmentStatus
        );
    }

    private String updateBody(
            String firstName,
            String email,
            Long department,
            Long manager,
            Long position,
            Long version
    ) {

        return """
                {
                    "firstName": "%s",
                    "lastName": "Employee",
                    "email": "%s",
                    "phoneNumber": "9876543210",
                    "address": "Updated Address",
                    "dateOfJoining": "2026-01-01",
                    "departmentId": %s,
                    "managerId": %s,
                    "positionId": %s,
                    "version": %s
                }
                """.formatted(
                firstName,
                email,
                department,
                manager,
                position,
                version
        );
    }

    private ResultActions performCreate(
            String token,
            String body
    ) throws Exception {

        return mockMvc.perform(
                post(BASE_URL)
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
        );
    }

    private ResultActions performUpdate(
            String token,
            Long employeeId,
            String body
    ) throws Exception {

        return mockMvc.perform(
                put(BASE_URL + "/" + employeeId)
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
        );
    }

    private Long createEmployee(
            String employeeCode,
            String email,
            Long manager,
            Long position,
            String employmentStatus
    ) throws Exception {

        MvcResult result = performCreate(
                hrToken,
                createBody(
                        employeeCode,
                        email,
                        departmentId,
                        manager,
                        position,
                        employmentStatus
                )
        )
                .andExpect(status().isCreated())
                .andReturn();

        Number id = JsonPath.read(
                result.getResponse().getContentAsString(),
                "$.data.id"
        );

        return id.longValue();
    }

    private Long createActiveEmployee() throws Exception {

        return createEmployee(
                uniqueCode(),
                uniqueEmail(),
                null,
                null,
                "ACTIVE"
        );
    }

    private Long createDepartment(boolean active) {

        return jdbcTemplate.queryForObject("""
                INSERT INTO departments (
                    department_code,
                    department_name,
                    is_active
                )
                VALUES (?, ?, ?)
                RETURNING id
                """,
                Long.class,
                uniqueCode(),
                "Test Department",
                active
        );
    }

    private Long createPosition() {

        return jdbcTemplate.queryForObject("""
                INSERT INTO positions (
                    position_code,
                    title,
                    department_id,
                    is_active
                )
                VALUES (?, ?, ?, TRUE)
                RETURNING id
                """,
                Long.class,
                uniqueCode(),
                "Test Position",
                departmentId
        );
    }

    private String createUser(
            Long employeeId,
            String role
    ) {

        String username = "test_" + UUID.randomUUID()
                .toString()
                .replace("-", "");

        String passwordHash =
                new org.springframework.security.crypto.bcrypt
                        .BCryptPasswordEncoder(12)
                        .encode(TEST_PASSWORD);

        Long userId = jdbcTemplate.queryForObject("""
                INSERT INTO users (
                    employee_id,
                    username,
                    password_hash,
                    is_enabled
                )
                VALUES (?, ?, ?, TRUE)
                RETURNING id
                """,
                Long.class,
                employeeId,
                username,
                passwordHash
        );

        jdbcTemplate.update("""
                INSERT INTO user_roles (
                    user_id,
                    role_id
                )
                SELECT ?, id
                FROM roles
                WHERE role_name = ?
                """, userId, role);

        return username;
    }

    @Test
    @DisplayName("01 - HR should create employee")
    void shouldCreateEmployee() throws Exception {

        String code = uniqueCode();
        String email = uniqueEmail();

        performCreate(
                hrToken,
                createBody(
                        code,
                        email,
                        departmentId,
                        manager2Id,
                        null,
                        "ACTIVE"
                )
        )
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.employeeId").value(code))
                .andExpect(jsonPath("$.data.email").value(email))
                .andExpect(jsonPath("$.data.employmentStatus")
                        .value("ACTIVE"))
                .andExpect(jsonPath("$.data.version").value(0));

        Long employeeId = findEmployeeId(code);

        Long balanceCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM leave_balances
                WHERE employee_id = ?
                AND balance_year =
                    EXTRACT(YEAR FROM CURRENT_DATE)::INTEGER
                """, Long.class, employeeId);

        Long leaveTypeCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM leave_types
                WHERE is_active = TRUE
                """, Long.class);

        assertEquals(leaveTypeCount, balanceCount);
    }

    @Test
    @DisplayName("02 - Duplicate employee ID should return 409")
    void shouldRejectDuplicateEmployeeId() throws Exception {

        String code = uniqueCode();

        createEmployee(
                code,
                uniqueEmail(),
                null,
                null,
                "ACTIVE"
        );

        performCreate(
                hrToken,
                createBody(
                        code.toLowerCase(java.util.Locale.ROOT),
                        uniqueEmail(),
                        departmentId,
                        null,
                        null,
                        "ACTIVE"
                )
        )
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("Employee ID already exists"));
    }

    @Test
    @DisplayName("03 - Duplicate email should return 409")
    void shouldRejectDuplicateEmail() throws Exception {

        String email = uniqueEmail();

        createEmployee(
                uniqueCode(),
                email,
                null,
                null,
                "ACTIVE"
        );

        performCreate(
                hrToken,
                createBody(
                        uniqueCode(),
                        email.toUpperCase(java.util.Locale.ROOT),
                        departmentId,
                        null,
                        null,
                        "ACTIVE"
                )
        )
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("Employee email already exists"));
    }

    @Test
    @DisplayName("04 - Invalid email should return 400")
    void shouldRejectInvalidEmail() throws Exception {

        performCreate(
                hrToken,
                createBody(
                        uniqueCode(),
                        "invalid-email",
                        departmentId,
                        null,
                        null,
                        "ACTIVE"
                )
        )
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("05 - Missing required fields should return 400")
    void shouldRejectMissingRequiredFields() throws Exception {

        performCreate(hrToken, "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data.employeeId").exists())
                .andExpect(jsonPath("$.data.firstName").exists())
                .andExpect(jsonPath("$.data.email").exists())
                .andExpect(jsonPath("$.data.departmentId").exists());
    }

    @Test
    @DisplayName("06 - Unknown department should return 404")
    void shouldRejectUnknownDepartment() throws Exception {

        performCreate(
                hrToken,
                createBody(
                        uniqueCode(),
                        uniqueEmail(),
                        Long.MAX_VALUE,
                        null,
                        null,
                        "ACTIVE"
                )
        )
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("07 - Inactive department should return 400")
    void shouldRejectInactiveDepartment() throws Exception {

        Long inactiveDepartmentId = createDepartment(false);

        performCreate(
                hrToken,
                createBody(
                        uniqueCode(),
                        uniqueEmail(),
                        inactiveDepartmentId,
                        null,
                        null,
                        "ACTIVE"
                )
        )
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Department must be active"));
    }

    @Test
    @DisplayName("08 - Inactive manager should return 400")
    void shouldRejectInactiveManager() throws Exception {

        Long inactiveManagerId = createEmployee(
                uniqueCode(),
                uniqueEmail(),
                null,
                null,
                "INACTIVE"
        );

        performCreate(
                hrToken,
                createBody(
                        uniqueCode(),
                        uniqueEmail(),
                        departmentId,
                        inactiveManagerId,
                        null,
                        "ACTIVE"
                )
        )
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Manager must be active"));
    }

    @Test
    @DisplayName("09 - Employee cannot be their own manager")
    void shouldRejectSelfManager() throws Exception {

        Long id = createActiveEmployee();

        performUpdate(
                hrToken,
                id,
                updateBody(
                        "Updated",
                        uniqueEmail(),
                        departmentId,
                        id,
                        null,
                        findVersion(id)
                )
        )
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Employee cannot be their own manager"));
    }

    @Test
    @DisplayName("10 - Circular reporting should return 400")
    void shouldRejectCircularReporting() throws Exception {

        Long managerA = createActiveEmployee();
        createUser(managerA, "MANAGER");

        Long managerB = createEmployee(
                uniqueCode(),
                uniqueEmail(),
                managerA,
                null,
                "ACTIVE"
        );

        createUser(managerB, "MANAGER");

        Long managerC = createEmployee(
                uniqueCode(),
                uniqueEmail(),
                managerB,
                null,
                "ACTIVE"
        );

        createUser(managerC, "MANAGER");

        performUpdate(
                hrToken,
                managerA,
                updateBody(
                        "Manager A",
                        uniqueEmail(),
                        departmentId,
                        managerC,
                        null,
                        findVersion(managerA)
                )
        )
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Circular reporting relationship detected"));
    }

    @Test
    @DisplayName("11 - HR should update employee")
    void shouldUpdateEmployee() throws Exception {

        Long id = createActiveEmployee();
        Long oldVersion = findVersion(id);
        String email = uniqueEmail();

        performUpdate(
                hrToken,
                id,
                updateBody(
                        "Updated Name",
                        email,
                        departmentId,
                        manager2Id,
                        null,
                        oldVersion
                )
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.firstName")
                        .value("Updated Name"))
                .andExpect(jsonPath("$.data.email").value(email))
                .andExpect(jsonPath("$.data.managerId")
                        .value(manager2Id.intValue()))
                .andExpect(jsonPath("$.data.version")
                        .value(oldVersion.intValue() + 1));

        String updatedName = jdbcTemplate.queryForObject("""
                SELECT first_name
                FROM employees
                WHERE id = ?
                """, String.class, id);

        assertEquals("Updated Name", updatedName);
    }

    @Test
    @DisplayName("12 - Stale version should return 409")
    void shouldRejectStaleVersion() throws Exception {

        Long id = createActiveEmployee();
        Long originalVersion = findVersion(id);

        performUpdate(
                hrToken,
                id,
                updateBody(
                        "First Update",
                        uniqueEmail(),
                        departmentId,
                        null,
                        null,
                        originalVersion
                )
        )
                .andExpect(status().isOk());

        performUpdate(
                hrToken,
                id,
                updateBody(
                        "Second Update",
                        uniqueEmail(),
                        departmentId,
                        null,
                        null,
                        originalVersion
                )
        )
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("Employee record was modified. Refresh and retry."));
    }

    @Test
    @DisplayName("13 - HR should view all employees")
    void shouldAllowHrToViewAllEmployees() throws Exception {

        Long totalEmployees = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM employees
                """, Long.class);

        mockMvc.perform(
                        get(BASE_URL)
                                .header("Authorization", bearer(hrToken))
                                .param("page", "0")
                                .param("size", "100")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements")
                        .value(totalEmployees.intValue()));
    }

    @Test
    @DisplayName("14 - Manager should view direct reports")
    void shouldAllowManagerToViewDirectReports() throws Exception {

        mockMvc.perform(
                        get(BASE_URL + "/" + employee1Id)
                                .header(
                                        "Authorization",
                                        bearer(manager2Token)
                                )
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id")
                        .value(employee1Id.intValue()));
    }

    @Test
    @DisplayName("15 - Manager should view indirect reports")
    void shouldAllowManagerToViewIndirectReports() throws Exception {

        mockMvc.perform(
                        get(BASE_URL + "/" + employee1Id)
                                .header(
                                        "Authorization",
                                        bearer(manager1Token)
                                )
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id")
                        .value(employee1Id.intValue()));
    }

    @Test
    @DisplayName("16 - Manager cannot view unrelated employee")
    void shouldRejectUnrelatedEmployeeAccess() throws Exception {

        mockMvc.perform(
                        get(BASE_URL + "/" + employee3Id)
                                .header(
                                        "Authorization",
                                        bearer(manager2Token)
                                )
                )
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("17 - Manager cannot view restricted personal fields")
    void shouldHideRestrictedPersonalFields() throws Exception {

        String code = uniqueCode();

        Long id = createEmployee(
                code,
                uniqueEmail(),
                manager2Id,
                null,
                "ACTIVE"
        );

        mockMvc.perform(
                        get(BASE_URL + "/" + id)
                                .header("Authorization", bearer(hrToken))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.phoneNumber")
                        .value("9876543210"))
                .andExpect(jsonPath("$.data.address")
                        .value("Test Address"));

        mockMvc.perform(
                        get(BASE_URL + "/" + id)
                                .header(
                                        "Authorization",
                                        bearer(manager2Token)
                                )
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.phoneNumber")
                        .doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.address")
                        .doesNotHaveJsonPath());

        mockMvc.perform(
                        get(BASE_URL)
                                .header(
                                        "Authorization",
                                        bearer(manager2Token)
                                )
                                .param("search", code)
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].address")
                        .doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.content[0].phoneNumber")
                        .doesNotHaveJsonPath());
    }

    @Test
    @DisplayName("18 - Manager cannot create employee")
    void shouldRejectEmployeeCreationByManager() throws Exception {

        performCreate(
                manager1Token,
                createBody(
                        uniqueCode(),
                        uniqueEmail(),
                        departmentId,
                        null,
                        null,
                        "ACTIVE"
                )
        )
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("19 - Employee should view own profile")
    void shouldAllowEmployeeToViewOwnProfile() throws Exception {

        mockMvc.perform(
                        get(BASE_URL + "/me")
                                .header(
                                        "Authorization",
                                        bearer(employeeToken)
                                )
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id")
                        .value(employee1Id.intValue()))
                .andExpect(jsonPath("$.data.employeeId")
                        .value("EMP004"));

        mockMvc.perform(
                        get(BASE_URL)
                                .header(
                                        "Authorization",
                                        bearer(employeeToken)
                                )
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].id")
                        .value(employee1Id.intValue()));
    }

    @Test
    @DisplayName("20 - Employee cannot view another employee")
    void shouldRejectAnotherEmployeeProfile() throws Exception {

        mockMvc.perform(
                        get(BASE_URL + "/" + hrId)
                                .header(
                                        "Authorization",
                                        bearer(employeeToken)
                                )
                )
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("21 - Employee should update own personal details")
    void shouldUpdateOwnPersonalDetails() throws Exception {

        Long id = createActiveEmployee();
        String username = createUser(id, "EMPLOYEE");
        String token = login(username);

        String body = """
                {
                    "phoneNumber": "9999999999",
                    "address": "Updated Personal Address"
                }
                """;

        mockMvc.perform(
                        patch(BASE_URL + "/me")
                                .header("Authorization", bearer(token))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body)
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.phoneNumber")
                        .value("9999999999"))
                .andExpect(jsonPath("$.data.address")
                        .value("Updated Personal Address"));

        String address = jdbcTemplate.queryForObject("""
                SELECT address
                FROM employees
                WHERE id = ?
                """, String.class, id);

        assertEquals("Updated Personal Address", address);
    }

    @Test
    @DisplayName("22 - Self-service must reject restricted fields")
    void shouldRejectRestrictedSelfServiceFields() throws Exception {

        Long id = createActiveEmployee();
        String username = createUser(id, "EMPLOYEE");
        String token = login(username);

        String body = """
                {
                    "phoneNumber": "9999999999",
                    "departmentId": 999,
                    "employmentStatus": "INACTIVE",
                    "managerId": 999
                }
                """;

        mockMvc.perform(
                        patch(BASE_URL + "/me")
                                .header("Authorization", bearer(token))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body)
                )
                .andExpect(status().isBadRequest());

        String status = jdbcTemplate.queryForObject("""
                SELECT employment_status
                FROM employees
                WHERE id = ?
                """, String.class, id);

        String phone = jdbcTemplate.queryForObject("""
                SELECT phone_number
                FROM employees
                WHERE id = ?
                """, String.class, id);

        assertEquals("ACTIVE", status);
        assertEquals("9876543210", phone);
    }

    @Test
    @DisplayName("23 - Employee cannot update master record")
    void shouldRejectMasterUpdateByEmployee() throws Exception {

        performUpdate(
                employeeToken,
                employee1Id,
                updateBody(
                        "Unauthorized Update",
                        uniqueEmail(),
                        departmentId,
                        manager2Id,
                        null,
                        findVersion(employee1Id)
                )
        )
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("24 - Search and filter employees")
    void shouldSearchAndFilterEmployees() throws Exception {

        String code = uniqueCode();

        createEmployee(
                code,
                uniqueEmail(),
                null,
                null,
                "ACTIVE"
        );

        mockMvc.perform(
                        get(BASE_URL)
                                .header("Authorization", bearer(hrToken))
                                .param("search", code)
                                .param(
                                        "departmentId",
                                        departmentId.toString()
                                )
                                .param("status", "ACTIVE")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].employeeId")
                        .value(code));

        mockMvc.perform(
                        get(BASE_URL)
                                .header("Authorization", bearer(hrToken))
                                .param("search", code)
                                .param("status", "INACTIVE")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    @DisplayName("25 - Server-side sorting and pagination")
    void shouldSortAndPaginateEmployees() throws Exception {

        String prefix = uniqueCode();

        createEmployee(
                prefix + "_B",
                uniqueEmail(),
                null,
                null,
                "ACTIVE"
        );

        createEmployee(
                prefix + "_A",
                uniqueEmail(),
                null,
                null,
                "ACTIVE"
        );

        mockMvc.perform(
                        get(BASE_URL)
                                .header("Authorization", bearer(hrToken))
                                .param("search", prefix)
                                .param("page", "0")
                                .param("size", "1")
                                .param("sortBy", "employeeId")
                                .param("direction", "asc")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.totalPages").value(2))
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].employeeId")
                        .value(prefix + "_A"));

        mockMvc.perform(
                        get(BASE_URL)
                                .header("Authorization", bearer(hrToken))
                                .param("search", prefix)
                                .param("page", "1")
                                .param("size", "1")
                                .param("sortBy", "employeeId")
                                .param("direction", "asc")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].employeeId")
                        .value(prefix + "_B"))
                .andExpect(jsonPath("$.data.last").value(true));
    }

    @Test
    @DisplayName("26 - Employee should be softly deactivated")
    void shouldSoftDeactivateEmployee() throws Exception {

        Long positionId = createPosition();

        Long id = createEmployee(
                uniqueCode(),
                uniqueEmail(),
                null,
                positionId,
                "ACTIVE"
        );

        createUser(id, "EMPLOYEE");

        mockMvc.perform(
                        delete(BASE_URL + "/" + id)
                                .header("Authorization", bearer(hrToken))
                )
                .andExpect(status().isNoContent());

        String employmentStatus = jdbcTemplate.queryForObject("""
                SELECT employment_status
                FROM employees
                WHERE id = ?
                """, String.class, id);

        Boolean enabled = jdbcTemplate.queryForObject("""
                SELECT is_enabled
                FROM users
                WHERE employee_id = ?
                """, Boolean.class, id);

        Long activeAssignments = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM employee_position_history
                WHERE employee_id = ?
                AND end_date IS NULL
                """, Long.class, id);

        Long historicalAssignments = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM employee_position_history
                WHERE employee_id = ?
                AND end_date IS NOT NULL
                """, Long.class, id);

        assertEquals("INACTIVE", employmentStatus);
        assertEquals(Boolean.FALSE, enabled);
        assertEquals(0L, activeAssignments.longValue());
        assertEquals(1L, historicalAssignments.longValue());
    }

    @Test
    @DisplayName("27 - Manager with active reports cannot be deactivated")
    void shouldRejectManagerDeactivationWithActiveReports()
            throws Exception {

        Long managerId = createActiveEmployee();

        createUser(managerId, "MANAGER");

        createEmployee(
                uniqueCode(),
                uniqueEmail(),
                managerId,
                null,
                "ACTIVE"
        );

        mockMvc.perform(
                        delete(BASE_URL + "/" + managerId)
                                .header("Authorization", bearer(hrToken))
                )
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("Reassign active direct reports before deactivation"));
    }

    @Test
    @DisplayName("28 - Outstanding approvals prevent deactivation")
    void shouldRejectDeactivationWithPendingApprovals()
            throws Exception {

        Long approverId = createActiveEmployee();
        createUser(approverId, "MANAGER");

        Long requesterId = createActiveEmployee();

        Long balanceId = jdbcTemplate.queryForObject("""
                SELECT id
                FROM leave_balances
                WHERE employee_id = ?
                AND available_days >= 1
                ORDER BY id
                LIMIT 1
                """, Long.class, requesterId);

        Long workflowId = jdbcTemplate.queryForObject("""
                SELECT id
                FROM approval_workflows
                WHERE is_active = TRUE
                ORDER BY id
                LIMIT 1
                """, Long.class);

        jdbcTemplate.update("""
                UPDATE leave_balances
                SET reserved_days = reserved_days + 1
                WHERE id = ?
                """, balanceId);

        Long leaveRequestId = jdbcTemplate.queryForObject("""
                INSERT INTO leave_requests (
                    employee_id,
                    leave_type_id,
                    balance_id,
                    balance_year,
                    workflow_id,
                    start_date,
                    end_date,
                    working_days,
                    reason,
                    status
                )
                SELECT
                    employee_id,
                    leave_type_id,
                    id,
                    balance_year,
                    ?,
                    make_date(balance_year, 1, 5),
                    make_date(balance_year, 1, 5),
                    1,
                    'Integration test leave',
                    'PENDING'
                FROM leave_balances
                WHERE id = ?
                RETURNING id
                """,
                Long.class,
                workflowId,
                balanceId
        );

        jdbcTemplate.update("""
                INSERT INTO leave_request_steps (
                    leave_request_id,
                    step_order,
                    step_name,
                    approver_type,
                    assigned_approver_id,
                    status
                )
                VALUES (
                    ?, 1,
                    'Manager Approval',
                    'DIRECT_MANAGER',
                    ?,
                    'PENDING'
                )
                """, leaveRequestId, approverId);

        mockMvc.perform(
                        delete(BASE_URL + "/" + approverId)
                                .header("Authorization", bearer(hrToken))
                )
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("Employee has outstanding approval responsibilities"));
    }

    @Test
    @DisplayName("29 - Deactivated employee cannot log in")
    void shouldRejectLoginForDeactivatedEmployee()
            throws Exception {

        Long id = createActiveEmployee();
        String username = createUser(id, "EMPLOYEE");

        assertNotNull(login(username));

        mockMvc.perform(
                        delete(BASE_URL + "/" + id)
                                .header("Authorization", bearer(hrToken))
                )
                .andExpect(status().isNoContent());

        String body = """
                {
                    "username": "%s",
                    "password": "%s"
                }
                """.formatted(username, TEST_PASSWORD);

        mockMvc.perform(
                        post("/api/v1/auth/login")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body)
                )
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("30 - Deactivated employee cannot use existing JWT")
    void shouldRejectExistingTokenAfterDeactivation()
            throws Exception {

        Long id = createActiveEmployee();
        String username = createUser(id, "EMPLOYEE");
        String oldToken = login(username);

        mockMvc.perform(
                        get(BASE_URL + "/me")
                                .header("Authorization", bearer(oldToken))
                )
                .andExpect(status().isOk());

        mockMvc.perform(
                        delete(BASE_URL + "/" + id)
                                .header("Authorization", bearer(hrToken))
                )
                .andExpect(status().isNoContent());

        mockMvc.perform(
                        get(BASE_URL + "/me")
                                .header("Authorization", bearer(oldToken))
                )
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("31 - Concurrent duplicate employee creation")
    void shouldPreventConcurrentDuplicateEmployeeCreation()
            throws Exception {

        String code = uniqueCode();

        String firstBody = createBody(
                code,
                uniqueEmail(),
                departmentId,
                null,
                null,
                "ACTIVE"
        );

        String secondBody = createBody(
                code,
                uniqueEmail(),
                departmentId,
                null,
                null,
                "ACTIVE"
        );

        List<Integer> statuses = executeConcurrentCreates(
                firstBody,
                secondBody
        );

        assertTrue(statuses.contains(201), statuses.toString());
        assertTrue(statuses.contains(409), statuses.toString());

        Long count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM employees
                WHERE employee_id = ?
                """, Long.class, code);

        assertEquals(1L, count.longValue());
    }

    @Test
    @DisplayName("32 - Concurrent same-position assignment")
    void shouldPreventConcurrentSamePositionAssignment()
            throws Exception {

        Long positionId = createPosition();

        String firstCode = uniqueCode();
        String secondCode = uniqueCode();

        String firstBody = createBody(
                firstCode,
                uniqueEmail(),
                departmentId,
                null,
                positionId,
                "ACTIVE"
        );

        String secondBody = createBody(
                secondCode,
                uniqueEmail(),
                departmentId,
                null,
                positionId,
                "ACTIVE"
        );

        List<Integer> statuses = executeConcurrentCreates(
                firstBody,
                secondBody
        );

        assertTrue(statuses.contains(201), statuses.toString());
        assertTrue(statuses.contains(409), statuses.toString());

        Long activeAssignments = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM employee_position_history
                WHERE position_id = ?
                AND end_date IS NULL
                """, Long.class, positionId);

        Long employeeCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM employees
                WHERE employee_id IN (?, ?)
                """, Long.class, firstCode, secondCode);

        assertEquals(1L, activeAssignments.longValue());
        assertEquals(1L, employeeCount.longValue());
    }

    private List<Integer> executeConcurrentCreates(
            String firstBody,
            String secondBody
    ) throws Exception {

        ExecutorService executor =
                Executors.newFixedThreadPool(2);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try {

            Future<Integer> first = executor.submit(
                    concurrentCreateTask(firstBody, ready, start)
            );

            Future<Integer> second = executor.submit(
                    concurrentCreateTask(secondBody, ready, start)
            );

            assertTrue(
                    ready.await(10, TimeUnit.SECONDS),
                    "Concurrent requests were not ready"
            );

            start.countDown();

            return List.of(
                    first.get(30, TimeUnit.SECONDS),
                    second.get(30, TimeUnit.SECONDS)
            );

        } finally {

            start.countDown();
            executor.shutdownNow();
        }
    }

    private Callable<Integer> concurrentCreateTask(
            String body,
            CountDownLatch ready,
            CountDownLatch start
    ) {

        return () -> {

            ready.countDown();

            if (!start.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException(
                        "Concurrent request timed out"
                );
            }

            MvcResult result = performCreate(hrToken, body)
                    .andReturn();

            return result.getResponse().getStatus();
        };
    }
}