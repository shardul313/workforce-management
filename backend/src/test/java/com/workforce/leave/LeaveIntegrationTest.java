package com.workforce.leave;

import com.jayway.jsonpath.JsonPath;
import com.workforce.config.BaseIntegrationTest;
import org.junit.jupiter.api.*;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class LeaveIntegrationTest extends BaseIntegrationTest {
    private static final String API = "/api/v1/leave";
    private static final int YEAR = 2026;
    private static final String FRIDAY = "2026-06-05";
    private static final String MONDAY = "2026-06-08";

    private String prefix;
    private String hr;
    private String manager;
    private String employee;
    private Long employeeId;
    private Long typeId;
    private int defaultDays;

    @BeforeEach
    void setUp() throws Exception {
        prefix = "LV_" + UUID.randomUUID().toString().substring(0, 8) + "_";
        Long managerId = jdbcTemplate.queryForObject("SELECT id FROM employees WHERE employee_id = 'EMP003'", Long.class);
        employeeId = person("EMP", managerId);
        hr = login("hradmin");
        manager = login("manager2");
        employee = login(prefix + "EMP");
        typeId = jdbcTemplate.queryForObject("SELECT id FROM leave_types WHERE code = 'CASUAL'", Long.class);
        defaultDays = jdbcTemplate.queryForObject("SELECT annual_days FROM leave_types WHERE id = ?", Integer.class, typeId);
    }

    @AfterEach
    void removeFixtures() {
        if (prefix == null) {
            return;
        }
        String employees = "SELECT id FROM employees WHERE starts_with(employee_id, ?)";
        String requests = "SELECT id FROM leave_requests WHERE employee_id IN (" + employees + ")";
        jdbcTemplate.update("DELETE FROM approval_history WHERE leave_request_id IN (" + requests + ")", prefix);
        jdbcTemplate.update("DELETE FROM leave_request_steps WHERE leave_request_id IN (" + requests + ")", prefix);
        jdbcTemplate.update("DELETE FROM leave_requests WHERE employee_id IN (" + employees + ")", prefix);
        jdbcTemplate.update("DELETE FROM leave_balances WHERE employee_id IN (" + employees + ")", prefix);
        jdbcTemplate.update("DELETE FROM user_roles WHERE user_id IN (SELECT id FROM users WHERE employee_id IN ("
                + employees + "))", prefix);
        jdbcTemplate.update("DELETE FROM users WHERE employee_id IN (" + employees + ")", prefix);
        jdbcTemplate.update("DELETE FROM employees WHERE starts_with(employee_id, ?)", prefix);
    }

    @Test
    void reservesWeekdaysAndSettlesAfterManagerAndHrApproval() throws Exception {
        balance(employee).andExpect(jsonPath(casual("availableDays")).value(org.hamcrest.Matchers.contains(defaultDays)));
        Long requestId = id(submit(employee, FRIDAY, MONDAY, typeId).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.request.workingDays").value(2))
                .andExpect(jsonPath("$.data.steps[1].status").value("WAITING")), "$.data.request.id");
        balance(employee).andExpect(jsonPath(casual("reservedDays")).value(org.hamcrest.Matchers.contains(2)))
                .andExpect(jsonPath(casual("availableDays")).value(org.hamcrest.Matchers.contains(defaultDays - 2)));
        read(manager, "/inbox").andExpect(jsonPath("$.data.content[?(@.id == " + requestId + ")]").isNotEmpty());
        read(hr, "/inbox").andExpect(jsonPath("$.data.content[?(@.id == " + requestId + ")]").isEmpty());

        Long managerStep = step(manager, requestId);
        decide(hr, requestId, managerStep, true, "").andExpect(status().isForbidden());
        decide(manager, requestId, managerStep, true, "Coverage arranged").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.request.status").value("PENDING"))
                .andExpect(jsonPath("$.data.steps[0].comment").value("Coverage arranged"));
        balance(employee).andExpect(jsonPath(casual("reservedDays")).value(org.hamcrest.Matchers.contains(2)));
        decide(manager, requestId, managerStep, true, "").andExpect(status().isConflict());

        read(hr, "/inbox").andExpect(jsonPath("$.data.content[?(@.id == " + requestId + ")]").isNotEmpty());
        decide(hr, requestId, step(hr, requestId), true, "").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.request.status").value("APPROVED"));
        balance(employee).andExpect(jsonPath(casual("reservedDays")).value(org.hamcrest.Matchers.contains(0)))
                .andExpect(jsonPath(casual("consumedDays")).value(org.hamcrest.Matchers.contains(2)));
        read(employee, "/requests?status=APPROVED").andExpect(jsonPath("$.data.totalElements").value(1));
        submit(employee, MONDAY, MONDAY, typeId).andExpect(status().isConflict());
    }

    @Test
    void recordsRejectionSkipsFutureStepsAndReleasesReservation() throws Exception {
        Long id = submitId(employee, FRIDAY, MONDAY);
        Long step = step(manager, id);
        decide(manager, id, step, false, " ").andExpect(status().isBadRequest());
        decide(manager, id, step, false, "Coverage unavailable").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.request.status").value("REJECTED"))
                .andExpect(jsonPath("$.data.steps[0].comment").value("Coverage unavailable"))
                .andExpect(jsonPath("$.data.steps[1].status").value("SKIPPED"));
        balance(employee).andExpect(jsonPath(casual("availableDays")).value(org.hamcrest.Matchers.contains(defaultDays)))
                .andExpect(jsonPath(casual("reservedDays")).value(org.hamcrest.Matchers.contains(0)));
        submit(employee, FRIDAY, MONDAY, typeId).andExpect(status().isCreated());
    }

    @Test
    void reservesOnlyAvailableDaysAndBlocksOverlappingRequestsAcrossTypes() throws Exception {
        allocate(hr, 2).andExpect(status().isOk());
        submitId(employee, FRIDAY, MONDAY);
        Long sick = jdbcTemplate.queryForObject("SELECT id FROM leave_types WHERE code = 'SICK'", Long.class);
        submit(employee, MONDAY, MONDAY, sick).andExpect(status().isConflict());
        submit(employee, "2026-06-09", "2026-06-09", typeId).andExpect(status().isConflict());
        allocate(hr, 1).andExpect(status().isConflict());
        balance(employee).andExpect(jsonPath(casual("availableDays")).value(org.hamcrest.Matchers.contains(0)));
    }

    @Test
    void validatesDatesTypesAndPagination() throws Exception {
        submit(employee, "2026-06-06", "2026-06-07", typeId).andExpect(status().isBadRequest());
        submit(employee, MONDAY, FRIDAY, typeId).andExpect(status().isBadRequest());
        submit(employee, "2026-12-31", "2027-01-01", typeId).andExpect(status().isBadRequest());
        submit(employee, FRIDAY, MONDAY, Long.MAX_VALUE).andExpect(status().isNotFound());
        read(employee, "/requests?size=101").andExpect(status().isBadRequest());
        read(employee, "/balances?year=1899").andExpect(status().isBadRequest());
        read(employee, "/requests").andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    void routesEmployeesWithoutManagersDirectlyToHr() throws Exception {
        person("ROOT", null);
        String root = login(prefix + "ROOT");
        Long id = id(submit(root, FRIDAY, MONDAY, typeId).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.steps.length()").value(1))
                .andExpect(jsonPath("$.data.steps[0].approverType").value("HR_ADMIN")), "$.data.request.id");
        decide(hr, id, step(hr, id), true, "").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.request.status").value("APPROVED"));
    }

    @Test
    void keepsRequestsPrivateAndRestrictsApprovalsAndAllocations() throws Exception {
        Long id = submitId(employee, FRIDAY, MONDAY);
        String otherManager = login("manager1");
        String otherEmployee = login("employee1");
        read(otherManager, "/requests/" + id).andExpect(status().isForbidden());
        read(otherEmployee, "/requests/" + id).andExpect(status().isForbidden());
        read(employee, "/inbox").andExpect(status().isForbidden());
        decide(employee, id, step(manager, id), true, "").andExpect(status().isForbidden());
        allocate(manager, defaultDays).andExpect(status().isForbidden());
        read(manager, "/employees/" + employeeId + "/balances?year=" + YEAR).andExpect(status().isForbidden());
        mockMvc.perform(get(API + "/requests")).andExpect(status().isUnauthorized());
    }

    @Test
    void concurrentSubmissionsReserveOnlyOnce() throws Exception {
        assertEquals(List.of(201, 409), race(() -> submit(employee, FRIDAY, MONDAY, typeId)
                .andReturn().getResponse().getStatus()));
        balance(employee).andExpect(jsonPath(casual("reservedDays")).value(org.hamcrest.Matchers.contains(2)));
    }

    @Test
    void concurrentDecisionsAdvanceTheStepOnlyOnce() throws Exception {
        Long id = submitId(employee, FRIDAY, MONDAY);
        Long step = step(manager, id);
        assertEquals(List.of(200, 409), race(() -> decide(manager, id, step, true, "")
                .andReturn().getResponse().getStatus()));
        read(hr, "/requests/" + id).andExpect(jsonPath("$.data.steps[0].status").value("APPROVED"))
                .andExpect(jsonPath("$.data.steps[1].status").value("PENDING"));
        balance(employee).andExpect(jsonPath(casual("reservedDays")).value(org.hamcrest.Matchers.contains(2)));
    }

    private List<Integer> race(Callable<Integer> operation) throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        Callable<Integer> request = () -> {
            ready.countDown();
            assertTrue(start.await(10, TimeUnit.SECONDS));
            return operation.call();
        };
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> first = pool.submit(request);
            Future<Integer> second = pool.submit(request);
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            return List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)).stream().sorted().toList();
        } finally {
            start.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    void overviewShowsOrganizationOrReportingTeamWithoutPrivateReason() throws Exception {
        Long direct = submitId(employee, FRIDAY, MONDAY);
        person("OUTSIDE", null);
        Long outside = submitId(login(prefix + "OUTSIDE"), FRIDAY, MONDAY);

        read(hr, "/overview?search=" + prefix + "&status=PENDING")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[?(@.id == " + outside + ")]").isNotEmpty())
                .andExpect(jsonPath("$.data.content[0].reason").doesNotExist());
        read(manager, "/overview?search=" + prefix + "&status=PENDING")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].id").value(direct));
        read(login("manager1"), "/overview?search=" + prefix + "EMP")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].id").value(direct));
        read(hr, "/overview?search=" + prefix + "&status=APPROVED")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(0));
        read(employee, "/overview").andExpect(status().isForbidden());
        read(hr, "/overview?size=101").andExpect(status().isBadRequest());
    }

    @Test
    void exposesGeneratedOpenApiAndSwaggerWithoutLogin() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                .andExpect(jsonPath("$.paths['/api/v1/leave/overview'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/auth/login'].post.security").isEmpty());
        mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
    }

    private Long person(String suffix, Long managerId) {
        String code = prefix + suffix;
        Long id = jdbcTemplate.queryForObject("""
                INSERT INTO employees(employee_id, first_name, last_name, email, date_of_joining, department_id, manager_id)
                SELECT ?, 'Leave', 'Test', ?, ?, department_id, ? FROM employees WHERE employee_id = 'EMP004' RETURNING id
                """, Long.class, code, code + "@example.com", LocalDate.of(2025, 1, 1), managerId);
        Long user = jdbcTemplate.queryForObject("""
                INSERT INTO users(employee_id, username, password_hash)
                SELECT ?, ?, password_hash FROM users WHERE username = 'employee1' RETURNING id
                """, Long.class, id, code);
        jdbcTemplate.update("INSERT INTO user_roles(user_id, role_id) SELECT ?, id FROM roles WHERE role_name = 'EMPLOYEE'", user);
        return id;
    }

    private String login(String username) throws Exception {
        return JsonPath.read(mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
                {"username":"%s","password":"12345678"}
                """.formatted(username))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),
                "$.accessToken");
    }

    private Long submitId(String token, String start, String end) throws Exception {
        return id(submit(token, start, end, typeId).andExpect(status().isCreated()), "$.data.request.id");
    }

    private Long step(String token, Long request) throws Exception {
        return id(read(token, "/requests/" + request).andExpect(status().isOk()), "$.data.request.currentStepId");
    }

    private Long id(ResultActions result, String path) throws Exception {
        Number value = JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
        return value.longValue();
    }

    private ResultActions submit(String token, String start, String end, Long type) throws Exception {
        return mockMvc.perform(post(API + "/requests").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"leaveTypeId":%d,"startDate":"%s","endDate":"%s","reason":"Planned leave"}
                        """.formatted(type, start, end)));
    }

    private ResultActions decide(String token, Long request, Long step, boolean approved, String comment) throws Exception {
        return mockMvc.perform(post(API + "/requests/" + request + "/decision").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"stepId":%d,"approved":%s,"comment":"%s"}
                        """.formatted(step, approved, comment)));
    }

    private ResultActions allocate(String token, int days) throws Exception {
        return mockMvc.perform(put(API + "/employees/" + employeeId + "/balances/" + typeId + "?year=" + YEAR)
                .header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"allocatedDays\":" + days + "}"));
    }

    private ResultActions balance(String token) throws Exception {
        return read(token, "/balances?year=" + YEAR).andExpect(status().isOk());
    }

    private String casual(String field) {
        return "$.data[?(@.code == 'CASUAL')]." + field;
    }

    private ResultActions read(String token, String path) throws Exception {
        return mockMvc.perform(get(API + path).header("Authorization", bearer(token)));
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}