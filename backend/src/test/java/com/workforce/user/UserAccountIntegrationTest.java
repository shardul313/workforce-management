package com.workforce.user;

import com.jayway.jsonpath.JsonPath;
import com.workforce.config.BaseIntegrationTest;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.util.Locale;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class UserAccountIntegrationTest extends BaseIntegrationTest {
    private static final String API = "/api/v1/admin/users";
    private static final String INITIAL_PASSWORD = "12345678";
    private static final String RESET_PASSWORD = "new-test-password";

    @Autowired
    private PasswordEncoder passwordEncoder;

    private String prefix;
    private String admin;
    private Long department;
    private Long employee;

    @BeforeEach
    void setUp() throws Exception {
        prefix = "acct_" + UUID.randomUUID().toString().substring(0, 8);
        admin = token("hradmin", INITIAL_PASSWORD);
        department = jdbcTemplate.queryForObject(
                "SELECT department_id FROM employees WHERE employee_id = 'EMP004'", Long.class);
        employee = employee("one", "ACTIVE");
    }

    @AfterEach
    void removeFixtures() {
        if (prefix == null) {
            return;
        }
        jdbcTemplate.update("""
                DELETE FROM user_roles WHERE user_id IN (SELECT u.id FROM users u
                    JOIN employees e ON e.id = u.employee_id WHERE starts_with(e.employee_id, ?))
                """, prefix + "_");
        jdbcTemplate.update("""
                DELETE FROM users WHERE employee_id IN (SELECT id FROM employees WHERE starts_with(employee_id, ?))
                """, prefix + "_");
        jdbcTemplate.update("DELETE FROM employees WHERE starts_with(employee_id, ?)", prefix + "_");
    }

    @Test
    void createsAccountWithEncodedPasswordAndTracksLogin() throws Exception {
        Long id = create("EMPLOYEE", "MANAGER");
        String hash = jdbcTemplate.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, id);
        assertNotEquals(INITIAL_PASSWORD, hash);
        assertTrue(passwordEncoder.matches(INITIAL_PASSWORD, hash));

        String user = token(prefix.toUpperCase(Locale.ROOT), INITIAL_PASSWORD);
        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(user)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.employeeId").value(employee))
                .andExpect(jsonPath("$.roles[?(@ == 'ROLE_MANAGER')]").isNotEmpty());
        read("/" + id).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.lastLoginAt").isNotEmpty())
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.data.password").doesNotExist());
    }

    @Test
    void filtersAccountsBySearchStatusAndRole() throws Exception {
        Long id = create("EMPLOYEE");
        read("?search=" + prefix.toUpperCase(Locale.ROOT) + "&enabled=true&role=EMPLOYEE&size=1")
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].id").value(id));
        read("?search=" + prefix + "&role=MANAGER").andExpect(jsonPath("$.data.totalElements").value(0));
        changeStatus(id, "disable").andExpect(status().isOk());
        read("?search=" + prefix + "&enabled=false").andExpect(jsonPath("$.data.totalElements").value(1));
        read("?size=101").andExpect(status().isBadRequest());
    }

    @Test
    void rejectsDuplicateUsernameAndSecondAccountForEmployee() throws Exception {
        create("EMPLOYEE");
        Long other = employee("two", "ACTIVE");
        createRequest(other, prefix.toUpperCase(Locale.ROOT), INITIAL_PASSWORD, "[\"MANAGER\"]")
                .andExpect(status().isConflict());
        createRequest(employee, prefix + "_another", INITIAL_PASSWORD, "[\"EMPLOYEE\"]")
                .andExpect(status().isConflict());
    }

    @Test
    void rejectsMissingInactiveAndInvalidAccountInputs() throws Exception {
        createRequest(Long.MAX_VALUE, prefix, INITIAL_PASSWORD, "[\"EMPLOYEE\"]").andExpect(status().isNotFound());
        createRequest(employee("inactive", "INACTIVE"), prefix, INITIAL_PASSWORD, "[\"EMPLOYEE\"]")
                .andExpect(status().isConflict());
        createRequest(employee, prefix, "short", "[\"EMPLOYEE\"]").andExpect(status().isBadRequest());
        createRequest(employee, prefix, "é".repeat(40), "[\"EMPLOYEE\"]").andExpect(status().isBadRequest());
        createRequest(employee, prefix, INITIAL_PASSWORD, "[]").andExpect(status().isBadRequest());
        createRequest(employee, prefix, INITIAL_PASSWORD, "[\"UNKNOWN\"]").andExpect(status().isBadRequest());
    }

    @Test
    void appliesRoleChangesToAlreadyIssuedTokens() throws Exception {
        Long id = create("EMPLOYEE");
        String user = token(prefix, INITIAL_PASSWORD);
        mockMvc.perform(get(API).header("Authorization", bearer(user))).andExpect(status().isForbidden());

        roles(id, "[\"HR_ADMIN\",\"MANAGER\"]").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roles.length()").value(2));
        mockMvc.perform(get(API).header("Authorization", bearer(user))).andExpect(status().isOk());

        roles(id, "[\"EMPLOYEE\"]").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roles[0]").value("EMPLOYEE"));
        mockMvc.perform(get(API).header("Authorization", bearer(user))).andExpect(status().isForbidden());
    }

    @Test
    void disabledAccountCannotSignInAndOldTokenStaysRevokedAfterEnable() throws Exception {
        Long id = create("EMPLOYEE");
        String oldToken = token(prefix, INITIAL_PASSWORD);
        changeStatus(id, "disable").andExpect(status().isOk()).andExpect(jsonPath("$.data.enabled").value(false));
        login(prefix, INITIAL_PASSWORD).andExpect(status().isUnauthorized());
        me(oldToken).andExpect(status().isUnauthorized());

        changeStatus(id, "enable").andExpect(status().isOk()).andExpect(jsonPath("$.data.enabled").value(true));
        me(oldToken).andExpect(status().isUnauthorized());
        me(token(prefix, INITIAL_PASSWORD)).andExpect(status().isOk());
    }

    @Test
    void passwordResetRevokesOldPasswordAndTokens() throws Exception {
        Long id = create("EMPLOYEE");
        String oldToken = token(prefix, INITIAL_PASSWORD);
        mockMvc.perform(patch(API + "/" + id + "/reset-password").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"" + RESET_PASSWORD + "\"}"))
                .andExpect(status().isNoContent());

        login(prefix, INITIAL_PASSWORD).andExpect(status().isUnauthorized());
        me(oldToken).andExpect(status().isUnauthorized());
        me(token(prefix, RESET_PASSWORD)).andExpect(status().isOk());
    }

    @Test
    void protectsAdminAccessAndRejectsEnablingInactiveEmployee() throws Exception {
        Long adminId = jdbcTemplate.queryForObject("SELECT id FROM users WHERE username = 'hradmin'", Long.class);
        changeStatus(adminId, "disable").andExpect(status().isConflict());
        roles(adminId, "[\"EMPLOYEE\"]").andExpect(status().isConflict());

        Long id = create("EMPLOYEE");
        mockMvc.perform(delete("/api/v1/employees/" + employee).header("Authorization", bearer(admin)))
                .andExpect(status().isNoContent());
        changeStatus(id, "enable").andExpect(status().isConflict());
    }

    @Test
    void restrictsAdministrationToHrAdmins() throws Exception {
        mockMvc.perform(get(API)).andExpect(status().isUnauthorized());
        String employeeToken = token("employee1", INITIAL_PASSWORD);
        String managerToken = token("manager2", INITIAL_PASSWORD);
        mockMvc.perform(get(API).header("Authorization", bearer(employeeToken))).andExpect(status().isForbidden());
        mockMvc.perform(get(API).header("Authorization", bearer(managerToken))).andExpect(status().isForbidden());
        mockMvc.perform(patch(API + "/1/disable").header("Authorization", bearer(managerToken)))
                .andExpect(status().isForbidden());
        read("/" + Long.MAX_VALUE).andExpect(status().isNotFound());
    }

    private Long employee(String suffix, String employmentStatus) {
        String code = prefix + "_" + suffix;
        return jdbcTemplate.queryForObject("""
                INSERT INTO employees(employee_id, first_name, last_name, email, date_of_joining,
                                      department_id, employment_status)
                VALUES (?, 'User', 'Test', ?, ?, ?, ?) RETURNING id
                """, Long.class, code, code + "@example.com", LocalDate.now().minusDays(30), department, employmentStatus);
    }

    private Long create(String... roles) throws Exception {
        String roleJson = "[\"" + String.join("\",\"", roles) + "\"]";
        Number id = JsonPath.read(createRequest(employee, prefix, INITIAL_PASSWORD, roleJson)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.password").doesNotExist())
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        return id.longValue();
    }

    private ResultActions createRequest(Long id, String username, String password, String roles) throws Exception {
        return mockMvc.perform(post(API).header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"employeeId":%d,"username":"%s","password":"%s","roles":%s}
                        """.formatted(id, username, password, roles)));
    }

    private ResultActions roles(Long id, String roles) throws Exception {
        return mockMvc.perform(put(API + "/" + id + "/roles").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"roles\":" + roles + "}"));
    }

    private ResultActions changeStatus(Long id, String action) throws Exception {
        return mockMvc.perform(patch(API + "/" + id + "/" + action).header("Authorization", bearer(admin)));
    }

    private ResultActions me(String token) throws Exception {
        return mockMvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(token)));
    }

    private ResultActions read(String path) throws Exception {
        return mockMvc.perform(get(API + path).header("Authorization", bearer(admin)));
    }

    private String token(String username, String password) throws Exception {
        return JsonPath.read(login(username, password).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString(), "$.accessToken");
    }

    private ResultActions login(String username, String password) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
                {"username":"%s","password":"%s"}
                """.formatted(username, password)));
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}