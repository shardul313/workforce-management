package com.workforce.workflow;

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

class WorkflowIntegrationTest extends BaseIntegrationTest {
    private static final String WORKFLOWS = "/api/v1/admin/workflows";
    private static final String LEAVE = "/api/v1/leave/requests";
    private static final String HR_STEP = """
            {"name":"HR review","approverType":"HR_ADMIN"}
            """.strip();
    private static final String MANAGER_STEP = """
            {"name":"Manager review","approverType":"DIRECT_MANAGER"}
            """.strip();

    private String prefix;
    private String hr;
    private Long originalWorkflow;

    @BeforeEach
    void setUp() throws Exception {
        prefix = "WF_" + UUID.randomUUID().toString().substring(0, 8) + "_";
        hr = login("hradmin");
        originalWorkflow = id(readActive(), "$.data.workflow.id");
    }

    @AfterEach
    void removeFixtures() {
        if (prefix == null || originalWorkflow == null) return;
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

        String versions = "SELECT id FROM approval_workflows WHERE starts_with(name, ?)";
        jdbcTemplate.update("UPDATE approval_workflows SET is_active = false WHERE starts_with(name, ?)", prefix);
        jdbcTemplate.update("UPDATE approval_workflows SET is_active = true WHERE id = ?", originalWorkflow);
        jdbcTemplate.update("DELETE FROM approval_steps WHERE workflow_id IN (" + versions + ")", prefix);
        jdbcTemplate.update("DELETE FROM approval_workflows WHERE starts_with(name, ?)", prefix);
    }

    @Test
    void createsInactiveVersionWithOrderedStepsAndListsIt() throws Exception {
        Long id = id(create("ORDERED", List.of(HR_STEP, MANAGER_STEP)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.workflow.active").value(false))
                .andExpect(jsonPath("$.data.workflow.name").value(prefix + "ORDERED"))
                .andExpect(jsonPath("$.data.steps[0].order").value(1))
                .andExpect(jsonPath("$.data.steps[0].approverType").value("HR_ADMIN"))
                .andExpect(jsonPath("$.data.steps[1].order").value(2))
                .andExpect(jsonPath("$.data.steps[1].approverType").value("DIRECT_MANAGER")), "$.data.workflow.id");
        assertEquals(originalWorkflow, id(readActive(), "$.data.workflow.id"));
        mockMvc.perform(get(WORKFLOWS + "?page=0&size=1").header("Authorization", bearer(hr)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].id").value(id));
        mockMvc.perform(get(WORKFLOWS + "/" + id).header("Authorization", bearer(hr)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.steps[1].name").value("Manager review"));
    }

    @Test
    void validatesWorkflowRulesAndUnknownVersions() throws Exception {
        create("EMPTY", List.of()).andExpect(status().isBadRequest());
        create("NO_HR", List.of(MANAGER_STEP)).andExpect(status().isBadRequest());
        create("DUPLICATE", List.of(HR_STEP, HR_STEP)).andExpect(status().isBadRequest());
        create("BLANK_STEP", List.of("{\"name\":\" \",\"approverType\":\"HR_ADMIN\"}"))
                .andExpect(status().isBadRequest());
        create("UNKNOWN_TYPE", List.of("{\"name\":\"Review\",\"approverType\":\"OTHER\"}"))
                .andExpect(status().isBadRequest());
        activate(Long.MAX_VALUE, originalWorkflow).andExpect(status().isNotFound());
        mockMvc.perform(get(WORKFLOWS + "?size=0").header("Authorization", bearer(hr)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void restrictsWorkflowAdministrationToHr() throws Exception {
        String manager = login("manager2");
        String employee = login("employee1");
        mockMvc.perform(get(WORKFLOWS)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(WORKFLOWS + "/active").header("Authorization", bearer(manager)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(WORKFLOWS).header("Authorization", bearer(employee))
                .contentType(MediaType.APPLICATION_JSON).content(versionBody("DENIED", List.of(HR_STEP))))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch(WORKFLOWS + "/" + originalWorkflow + "/activate").header("Authorization", bearer(manager))
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void activatesOneVersionAndRejectsStaleChanges() throws Exception {
        Long first = version("FIRST", List.of(HR_STEP));
        Long second = version("SECOND", List.of(HR_STEP));
        activate(first, originalWorkflow).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.workflow.active").value(true));
        activate(first, originalWorkflow).andExpect(status().isOk());
        activate(second, originalWorkflow).andExpect(status().isConflict());
        assertEquals(first, id(readActive(), "$.data.workflow.id"));
        activate(originalWorkflow, first).andExpect(status().isOk());
        assertEquals(originalWorkflow, id(readActive(), "$.data.workflow.id"));
    }

    @Test
    void concurrentActivationsWithSameExpectedVersionHaveOneWinner() throws Exception {
        Long first = version("RACE_A", List.of(HR_STEP));
        Long second = version("RACE_B", List.of(HR_STEP, MANAGER_STEP));
        var results = race(() -> activate(first, originalWorkflow).andReturn().getResponse().getStatus(),
                () -> activate(second, originalWorkflow).andReturn().getResponse().getStatus());
        assertEquals(List.of(200, 409), results.stream().sorted().toList());
        Long current = id(readActive(), "$.data.workflow.id");
        assertTrue(current.equals(first) || current.equals(second));
        assertEquals(1, jdbcTemplate.queryForObject("""
                SELECT count(*) FROM approval_workflows WHERE workflow_code = 'DEFAULT_LEAVE' AND is_active
                """, Integer.class));
    }

    @Test
    void concurrentVersionCreationAssignsDistinctConsecutiveNumbers() throws Exception {
        var versions = race(
                () -> id(create("SEQ_A", List.of(HR_STEP)).andExpect(status().isCreated()), "$.data.workflow.version"),
                () -> id(create("SEQ_B", List.of(HR_STEP)).andExpect(status().isCreated()), "$.data.workflow.version")
        ).stream().sorted().toList();
        assertEquals(1L, versions.get(1) - versions.get(0));
    }

    @Test
    void existingRequestsKeepTheirSnapshotAndNewRequestsUseActivatedOrder() throws Exception {
        Long managerFirst = version("MANAGER_FIRST", List.of(MANAGER_STEP, HR_STEP));
        Long hrFirst = version("HR_FIRST", List.of(
                "{\"name\":\"HR first review\",\"approverType\":\"HR_ADMIN\"}", MANAGER_STEP));
        activate(managerFirst, originalWorkflow).andExpect(status().isOk());

        String manager = login("manager2");
        String employee = employee("EMP");
        ResultActions old = submit(employee, LocalDate.of(2026, 6, 15)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.request.workflowId").value(managerFirst))
                .andExpect(jsonPath("$.data.steps[0].name").value("Manager review"));
        Long oldRequest = id(old, "$.data.request.id");
        Long oldStep = id(old, "$.data.request.currentStepId");

        activate(hrFirst, managerFirst).andExpect(status().isOk());
        mockMvc.perform(get(LEAVE + "/" + oldRequest).header("Authorization", bearer(employee)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.request.workflowId").value(managerFirst))
                .andExpect(jsonPath("$.data.request.currentStepId").value(oldStep));
        decide(hr, oldRequest, oldStep).andExpect(status().isForbidden());
        ResultActions managerDecision = decide(manager, oldRequest, oldStep).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.request.currentStepName").value("HR review"));
        decide(hr, oldRequest, id(managerDecision, "$.data.request.currentStepId")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.request.status").value("APPROVED"));

        ResultActions newer = submit(employee, LocalDate.of(2026, 6, 16)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.request.workflowId").value(hrFirst))
                .andExpect(jsonPath("$.data.request.currentStepName").value("HR first review"))
                .andExpect(jsonPath("$.data.steps[1].status").value("WAITING"));
        Long newRequest = id(newer, "$.data.request.id");
        Long hrStep = id(newer, "$.data.request.currentStepId");
        decide(manager, newRequest, hrStep).andExpect(status().isForbidden());
        ResultActions hrDecision = decide(hr, newRequest, hrStep).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.request.currentStepName").value("Manager review"));
        decide(manager, newRequest, id(hrDecision, "$.data.request.currentStepId")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.request.status").value("APPROVED"));
    }

    private <T> List<T> race(Callable<T> first, Callable<T> second) throws Exception {
        var start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            Future<T> left = executor.submit(() -> { assertTrue(start.await(10, TimeUnit.SECONDS)); return first.call(); });
            Future<T> right = executor.submit(() -> { assertTrue(start.await(10, TimeUnit.SECONDS)); return second.call(); });
            start.countDown();
            return List.of(left.get(15, TimeUnit.SECONDS), right.get(15, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
    }

    private ResultActions readActive() throws Exception {
        return mockMvc.perform(get(WORKFLOWS + "/active").header("Authorization", bearer(hr))).andExpect(status().isOk());
    }

    private Long version(String name, List<String> steps) throws Exception {
        return id(create(name, steps).andExpect(status().isCreated()), "$.data.workflow.id");
    }

    private String versionBody(String name, List<String> steps) {
        return """
                {"name":"%s","steps":[%s]}
                """.formatted(prefix + name, String.join(",", steps));
    }

    private ResultActions create(String name, List<String> steps) throws Exception {
        return mockMvc.perform(post(WORKFLOWS).header("Authorization", bearer(hr))
                .contentType(MediaType.APPLICATION_JSON).content(versionBody(name, steps)));
    }

    private ResultActions activate(Long id, Long expected) throws Exception {
        return mockMvc.perform(patch(WORKFLOWS + "/" + id + "/activate").header("Authorization", bearer(hr))
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"expectedActiveId":%s}
                        """.formatted(expected)));
    }

    private String employee(String suffix) throws Exception {
        String code = prefix + suffix;
        Long id = jdbcTemplate.queryForObject("""
                INSERT INTO employees(employee_id, first_name, last_name, email, date_of_joining, department_id, manager_id)
                SELECT ?, 'Workflow', 'Test', ?, ?, department_id, id FROM employees WHERE employee_id = 'EMP003'
                RETURNING id
                """, Long.class, code, code + "@example.com", LocalDate.of(2025, 1, 1));
        Long user = jdbcTemplate.queryForObject("""
                INSERT INTO users(employee_id, username, password_hash)
                SELECT ?, ?, password_hash FROM users WHERE username = 'employee1' RETURNING id
                """, Long.class, id, code);
        jdbcTemplate.update("INSERT INTO user_roles(user_id, role_id) SELECT ?, id FROM roles WHERE role_name = 'EMPLOYEE'", user);
        return login(code);
    }

    private ResultActions submit(String token, LocalDate date) throws Exception {
        Long type = jdbcTemplate.queryForObject("SELECT id FROM leave_types WHERE code = 'CASUAL'", Long.class);
        return mockMvc.perform(post(LEAVE).header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"leaveTypeId":%d,"startDate":"%s","endDate":"%s","reason":"Workflow snapshot test"}
                        """.formatted(type, date, date)));
    }

    private ResultActions decide(String token, Long id, Long step) throws Exception {
        return mockMvc.perform(post(LEAVE + "/" + id + "/decision").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"stepId":%d,"approved":true}
                        """.formatted(step)));
    }

    private Long id(ResultActions result, String path) throws Exception {
        Number value = JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
        return value.longValue();
    }

    private String login(String username) throws Exception {
        return JsonPath.read(mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"username":"%s","password":"12345678"}
                        """.formatted(username))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),
                "$.accessToken");
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}