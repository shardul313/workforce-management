package com.workforce.position;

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

class PositionIntegrationTest extends BaseIntegrationTest {
    private static final String API = "/api/v1/positions";
    private static final LocalDate TODAY = LocalDate.now();

    private String prefix;
    private String hr;
    private Long department;
    private Long employee;
    private Long otherEmployee;

    @BeforeEach
    void setUp() throws Exception {
        prefix = "POS_" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        hr = login("hradmin");
        department = jdbcTemplate.queryForObject("SELECT department_id FROM employees WHERE employee_id='EMP004'", Long.class);
        employee = employee("A", department, "ACTIVE");
        otherEmployee = employee("B", department, "ACTIVE");
    }

    @AfterEach
    void removeFixtures() {
        if (prefix == null) return;
        String pattern = prefix + "_";
        jdbcTemplate.update("""
                DELETE FROM employee_position_history WHERE position_id IN
                    (SELECT id FROM positions WHERE starts_with(position_code, ?))
                """, pattern);
        jdbcTemplate.update("UPDATE positions SET reporting_position_id = NULL WHERE starts_with(position_code, ?)", pattern);
        jdbcTemplate.update("DELETE FROM positions WHERE starts_with(position_code, ?)", pattern);
        jdbcTemplate.update("DELETE FROM employees WHERE starts_with(employee_id, ?)", pattern);
    }

    @Test
    void createsSearchesAndUpdatesPosition() throws Exception {
        Long id = create("ALPHA", null);
        read(hr, "?search=alpha&departmentId=" + department + "&active=true&vacant=true")
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[?(@.id == " + id + ")]").isNotEmpty());
        mockMvc.perform(put(API + "/" + id).header("Authorization", bearer(hr))
                .contentType(MediaType.APPLICATION_JSON).content(positionBody("Updated Analyst", null)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.title").value("Updated Analyst"));
        read(hr, "/" + id).andExpect(jsonPath("$.data.positionCode").value(prefix + "_ALPHA"));
        read(hr, "?size=101").andExpect(status().isBadRequest());
    }

    @Test
    void rejectsCaseInsensitiveDuplicate() throws Exception {
        create("DUP", null);
        createRequest((prefix + "_DUP").toLowerCase(), null).andExpect(status().isConflict());
    }

    @Test
    void rejectsReportingCyclesAndDeactivationOfReportingParent() throws Exception {
        Long parent = create("PARENT", null);
        Long child = create("CHILD", parent);
        mockMvc.perform(put(API + "/" + parent).header("Authorization", bearer(hr))
                .contentType(MediaType.APPLICATION_JSON).content(positionBody("Parent", child)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(delete(API + "/" + parent).header("Authorization", bearer(hr)))
                .andExpect(status().isConflict());
    }

    @Test
    void deactivatesAndReactivatesVacancy() throws Exception {
        Long id = create("VACANT", null);
        mockMvc.perform(delete(API + "/" + id).header("Authorization", bearer(hr)))
                .andExpect(status().isNoContent());
        read(hr, "/" + id).andExpect(jsonPath("$.data.active").value(false));
        assign(id, employee, TODAY).andExpect(status().isBadRequest());
        mockMvc.perform(patch(API + "/" + id + "/activate").header("Authorization", bearer(hr)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.active").value(true));
        read(hr, "/vacant?departmentId=" + department + "&size=100")
                .andExpect(jsonPath("$.data.content[?(@.id == " + id + ")]").isNotEmpty());
    }

    @Test
    void reassignsAndPreservesHistoryThenEndsAssignment() throws Exception {
        Long first = create("FIRST", null);
        Long second = create("SECOND", null);
        assign(first, employee, TODAY.minusDays(2)).andExpect(status().isCreated());
        assign(second, employee, TODAY.minusDays(1)).andExpect(status().isCreated());
        read(hr, "/" + first + "/history").andExpect(jsonPath("$.data[0].endDate").value(TODAY.minusDays(1).toString()));
        read(hr, "/employees/" + employee + "/current").andExpect(jsonPath("$.data.positionId").value(second));
        end(second, TODAY.minusDays(2)).andExpect(status().isBadRequest());
        end(second, TODAY).andExpect(status().isOk()).andExpect(jsonPath("$.data.active").value(false));
        read(hr, "/employees/" + employee + "/current").andExpect(status().isNotFound());
        read(hr, "/employees/" + employee + "/history").andExpect(jsonPath("$.data.length()").value(2));
        assign(second, otherEmployee, TODAY.minusDays(1)).andExpect(status().isConflict());
    }

    @Test
    void failedReassignmentPreservesCurrentPosition() throws Exception {
        Long first = create("CURRENT", null);
        Long second = create("TAKEN", null);
        assign(first, employee, TODAY).andExpect(status().isCreated());
        assign(second, otherEmployee, TODAY).andExpect(status().isCreated());
        assign(second, employee, TODAY).andExpect(status().isConflict());
        read(hr, "/employees/" + employee + "/current").andExpect(jsonPath("$.data.positionId").value(first));
        mockMvc.perform(delete(API + "/" + first).header("Authorization", bearer(hr)))
                .andExpect(status().isConflict());
    }

    @Test
    void rejectsInactiveEmployeesAndDepartmentMismatch() throws Exception {
        Long id = create("VALIDATION", null);
        assign(id, employee("INACTIVE", department, "INACTIVE"), TODAY).andExpect(status().isBadRequest());
        Long otherDepartment = jdbcTemplate.queryForObject(
                "SELECT min(id) FROM departments WHERE id <> ?", Long.class, department);
        assign(id, employee("REMOTE", otherDepartment, "ACTIVE"), TODAY).andExpect(status().isBadRequest());
        assign(id, employee, TODAY.plusDays(1)).andExpect(status().isBadRequest());
    }

    @Test
    void restrictsEmployeeAndManagerAccess() throws Exception {
        String employeeToken = login("employee1");
        String managerToken = login("manager2");
        Long id = create("PRIVATE", null);
        read(employeeToken, "/vacant").andExpect(status().isForbidden());
        read(employeeToken, "/" + id).andExpect(status().isForbidden());
        read(managerToken, "/" + id).andExpect(status().isForbidden());
        read(employeeToken, "/employees/" + otherEmployee + "/history").andExpect(status().isForbidden());
        assign(id, employee, TODAY).andExpect(status().isCreated());
        read(employeeToken, "/" + id + "/history").andExpect(status().isForbidden());
        mockMvc.perform(delete(API + "/" + id).header("Authorization", bearer(employeeToken)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(API)).andExpect(status().isUnauthorized());
    }

    @Test
    void managersCanViewTeamAssignmentsAndScopedSearch() throws Exception {
        String managerToken = login("manager2");
        Long manager = jdbcTemplate.queryForObject("SELECT id FROM employees WHERE employee_id='EMP003'", Long.class);
        jdbcTemplate.update("UPDATE employees SET manager_id = ? WHERE id = ?", manager, employee);
        Long teamPosition = create("TEAM", null);
        Long outsidePosition = create("OUTSIDE", null);
        assign(teamPosition, employee, TODAY).andExpect(status().isCreated());
        assign(outsidePosition, otherEmployee, TODAY).andExpect(status().isCreated());

        read(managerToken, "/" + teamPosition).andExpect(status().isOk());
        read(managerToken, "/" + outsidePosition).andExpect(status().isForbidden());
        read(managerToken, "?search=" + prefix)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].id").value(teamPosition));
        read(managerToken, "/employees/" + employee + "/current")
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.positionId").value(teamPosition));
    }

    @Test
    void concurrentAssignmentsProduceOneSuccessAndOneConflict() throws Exception {
        Long id = create("RACE", null);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> first = pool.submit(() -> concurrentAssign(start, id, employee));
            Future<Integer> second = pool.submit(() -> concurrentAssign(start, id, otherEmployee));
            start.countDown();
            var statuses = List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS))
                    .stream().sorted().toList();
            assertEquals(List.of(201, 409), statuses);
        } finally {
            pool.shutdownNow();
        }
        read(hr, "/" + id + "/history").andExpect(jsonPath("$.data.length()").value(1));
    }

    private int concurrentAssign(CountDownLatch start, Long positionId, Long employeeId) throws Exception {
        assertTrue(start.await(10, TimeUnit.SECONDS));
        return assign(positionId, employeeId, TODAY).andReturn().getResponse().getStatus();
    }

    private Long employee(String suffix, Long departmentId, String status) {
        String code = prefix + "_" + suffix;
        return jdbcTemplate.queryForObject("""
                INSERT INTO employees(employee_id, first_name, last_name, email, date_of_joining,
                                      department_id, employment_status)
                VALUES (?, 'Position', 'Test', ?, ?, ?, ?) RETURNING id
                """, Long.class, code, code + "@example.com", TODAY.minusDays(30), departmentId, status);
    }

    private String login(String username) throws Exception {
        return JsonPath.read(mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"username":"%s","password":"12345678"}
                        """.formatted(username)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.accessToken");
    }

    private Long create(String suffix, Long parent) throws Exception {
        Number id = JsonPath.read(createRequest(prefix + "_" + suffix, parent).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        return id.longValue();
    }

    private ResultActions createRequest(String code, Long parent) throws Exception {
        return mockMvc.perform(post(API).header("Authorization", bearer(hr)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"positionCode\":\"" + code + "\"," + positionBody("Analyst " + code, parent).substring(1)));
    }

    private String positionBody(String title, Long parent) {
        return """
                {"title":"%s","departmentId":%d,"reportingPositionId":%s}
                """.formatted(title, department, parent);
    }

    private ResultActions assign(Long position, Long employeeId, LocalDate start) throws Exception {
        return mockMvc.perform(post(API + "/" + position + "/assign").header("Authorization", bearer(hr))
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"employeeId":%d,"startDate":"%s"}
                        """.formatted(employeeId, start)));
    }

    private ResultActions end(Long position, LocalDate end) throws Exception {
        return mockMvc.perform(patch(API + "/" + position + "/end-assignment").header("Authorization", bearer(hr))
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"endDate":"%s"}
                        """.formatted(end)));
    }

    private ResultActions read(String token, String path) throws Exception {
        return mockMvc.perform(get(API + path).header("Authorization", bearer(token)));
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}