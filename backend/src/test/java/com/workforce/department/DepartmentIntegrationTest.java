
package com.workforce.department;

import com.workforce.config.BaseIntegrationTest;
import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;
import java.util.List;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request
        .MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result
        .MockMvcResultMatchers.*;

class DepartmentIntegrationTest
        extends BaseIntegrationTest {

    private static final String BASE_URL =
            "/api/v1/departments";

    private String hrToken;
    private String managerToken;
    private String employeeToken;

    @BeforeEach
    void setUp() throws Exception {

        hrToken = login("hradmin");
        managerToken = login("manager1");
        employeeToken = login("employee1");
    }

    private String login(String username)
            throws Exception {

        String body = """
            {
                "username": "%s",
                "password": "12345678"
            }
            """.formatted(username);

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

        return "TEST_" + UUID.randomUUID()
                .toString()
                .substring(0, 12)
                .toUpperCase();
    }

    private String departmentBody(
            String code,
            String name,
            Long parentId
    ) {

        return """
            {
                "departmentCode": "%s",
                "departmentName": "%s",
                "description": "Integration test department",
                "parentDepartmentId": %s
            }
            """.formatted(code, name, parentId);
    }

    private String updateBody(
            String name,
            Long parentId
    ) {

        return """
            {
                "departmentName": "%s",
                "description": "Updated description",
                "parentDepartmentId": %s
            }
            """.formatted(name, parentId);
    }

    private Long createDepartment(
            String code,
            String name,
            Long parentId
    ) throws Exception {

        MvcResult result = mockMvc.perform(
                post(BASE_URL)
                        .header(
                                "Authorization",
                                bearer(hrToken)
                        )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                departmentBody(
                                        code,
                                        name,
                                        parentId
                                )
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

    @Test
    @DisplayName("01 - HR can create a department")
    void shouldCreateDepartment() throws Exception {

        String code = uniqueCode();

        mockMvc.perform(
                post(BASE_URL)
                        .header(
                                "Authorization",
                                bearer(hrToken)
                        )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                departmentBody(
                                        code,
                                        "Engineering",
                                        null
                                )
                        )
        )
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.departmentCode")
                        .value(code))
                .andExpect(jsonPath("$.data.departmentName")
                        .value("Engineering"))
                .andExpect(jsonPath("$.data.active").value(true));

        Integer count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM public.departments
                WHERE department_code = ?
                """,
                Integer.class,
                code
        );

        assertEquals(1, count);
    }

    @Test
    @DisplayName("02 - HR can create a child department")
    void shouldCreateChildDepartment() throws Exception {

        Long parentId = createDepartment(
                uniqueCode(),
                "Parent Department",
                null
        );

        mockMvc.perform(
                post(BASE_URL)
                        .header(
                                "Authorization",
                                bearer(hrToken)
                        )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                departmentBody(
                                        uniqueCode(),
                                        "Child Department",
                                        parentId
                                )
                        )
        )
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.parentDepartmentId")
                        .value(parentId.intValue()));
    }

    @Test
    @DisplayName("03 - HR can update a department")
    void shouldUpdateDepartment() throws Exception {

        Long id = createDepartment(
                uniqueCode(),
                "Old Name",
                null
        );

        mockMvc.perform(
                put(BASE_URL + "/" + id)
                        .header(
                                "Authorization",
                                bearer(hrToken)
                        )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                updateBody(
                                        "Updated Name",
                                        null
                                )
                        )
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.departmentName")
                        .value("Updated Name"));
    }

    @Test
    @DisplayName("04 - Retrieve department by ID")
    void shouldGetDepartmentById() throws Exception {

        Long id = createDepartment(
                uniqueCode(),
                "Finance",
                null
        );

        mockMvc.perform(
                get(BASE_URL + "/" + id)
                        .header(
                                "Authorization",
                                bearer(hrToken)
                        )
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id")
                        .value(id.intValue()))
                .andExpect(jsonPath("$.data.departmentName")
                        .value("Finance"));
    }

    @Test
    @DisplayName("05 - Search departments by code")
    void shouldSearchDepartments() throws Exception {

        String code = uniqueCode();

        createDepartment(
                code,
                "Search Department",
                null
        );

        mockMvc.perform(
                get(BASE_URL)
                        .header(
                                "Authorization",
                                bearer(hrToken)
                        )
                        .param("search", code)
                        .param("active", "true")
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements")
                        .value(1))
                .andExpect(
                        jsonPath(
                            "$.data.content[0].departmentCode"
                        ).value(code)
                );
    }

    @Test
    @DisplayName("06 - Pagination and sorting")
    void shouldPaginateDepartments() throws Exception {

        String prefix = uniqueCode();

        createDepartment(
                prefix + "_A",
                "Alpha",
                null
        );

        createDepartment(
                prefix + "_B",
                "Beta",
                null
        );

        mockMvc.perform(
                get(BASE_URL)
                        .header(
                                "Authorization",
                                bearer(hrToken)
                        )
                        .param("search", prefix)
                        .param("page", "0")
                        .param("size", "1")
                        .param("sortBy", "departmentName")
                        .param("direction", "asc")
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page").value(0))
                .andExpect(jsonPath("$.data.size").value(1))
                .andExpect(jsonPath("$.data.totalElements")
                        .value(2))
                .andExpect(jsonPath("$.data.totalPages")
                        .value(2))
                .andExpect(jsonPath("$.data.content.length()")
                        .value(1))
                .andExpect(
                        jsonPath(
                            "$.data.content[0].departmentName"
                        ).value("Alpha")
                );
    }

    @Test
    @DisplayName("07 - Retrieve department hierarchy")
    void shouldGetDepartmentTree() throws Exception {

        Long parentId = createDepartment(
                uniqueCode(),
                "Tree Parent",
                null
        );

        Long childId = createDepartment(
                uniqueCode(),
                "Tree Child",
                parentId
        );

        MvcResult result = mockMvc.perform(
                get(BASE_URL + "/tree")
                        .header(
                                "Authorization",
                                bearer(hrToken)
                        )
        )
                .andExpect(status().isOk())
                .andReturn();

        String response =
                result.getResponse().getContentAsString();

        List<Number> children = JsonPath.read(
                response,
                "$.data[?(@.id == " + parentId
                        + ")].children[*].id"
        );

        assertTrue(
                children.stream().anyMatch(
                        id -> id.longValue() == childId
                )
        );
    }

    @Test
    @DisplayName("08 - Reject duplicate department code")
    void shouldRejectDuplicateDepartment() throws Exception {

        String code = uniqueCode();

        createDepartment(
                code,
                "Original Department",
                null
        );

        mockMvc.perform(
                post(BASE_URL)
                        .header(
                                "Authorization",
                                bearer(hrToken)
                        )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                departmentBody(
                                        code,
                                        "Duplicate Department",
                                        null
                                )
                        )
        )
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message")
                        .value("Department code already exists"));
    }

    @Test
    @DisplayName("09 - Reject missing required fields")
    void shouldRejectInvalidRequest() throws Exception {

        mockMvc.perform(
                post(BASE_URL)
                        .header(
                                "Authorization",
                                bearer(hrToken)
                        )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {
                                "departmentCode": "",
                                "departmentName": ""
                            }
                            """)
        )
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message")
                        .value("Validation failed"))
                .andExpect(jsonPath("$.data.departmentCode")
                        .exists())
                .andExpect(jsonPath("$.data.departmentName")
                        .exists());
    }

    @Test
    @DisplayName("10 - Return 404 for missing department")
    void shouldReturnNotFound() throws Exception {

        mockMvc.perform(
                get(BASE_URL + "/" + Long.MAX_VALUE)
                        .header(
                                "Authorization",
                                bearer(hrToken)
                        )
        )
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("11 - Reject department as its own parent")
    void shouldPreventSelfParent() throws Exception {

        Long id = createDepartment(
                uniqueCode(),
                "Self Parent",
                null
        );

        mockMvc.perform(
                put(BASE_URL + "/" + id)
                        .header(
                                "Authorization",
                                bearer(hrToken)
                        )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                updateBody(
                                        "Self Parent",
                                        id
                                )
                        )
        )
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(
                        "Department cannot be its own parent"
                ));
    }

    @Test
    @DisplayName("12 - Reject indirect hierarchy cycle")
    void shouldPreventIndirectCycle() throws Exception {

        Long departmentA = createDepartment(
                uniqueCode(),
                "Department A",
                null
        );

        Long departmentB = createDepartment(
                uniqueCode(),
                "Department B",
                departmentA
        );

        Long departmentC = createDepartment(
                uniqueCode(),
                "Department C",
                departmentB
        );

        mockMvc.perform(
                put(BASE_URL + "/" + departmentA)
                        .header(
                                "Authorization",
                                bearer(hrToken)
                        )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                updateBody(
                                        "Department A",
                                        departmentC
                                )
                        )
        )
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(
                        "Department hierarchy cycle detected"
                ));
    }

    @Test
    @DisplayName("13 - Soft deactivate empty department")
    void shouldDeactivateDepartment() throws Exception {

        Long id = createDepartment(
                uniqueCode(),
                "Empty Department",
                null
        );

        mockMvc.perform(
                delete(BASE_URL + "/" + id)
                        .header(
                                "Authorization",
                                bearer(hrToken)
                        )
        )
                .andExpect(status().isNoContent());

        Boolean active = jdbcTemplate.queryForObject(
                """
                SELECT is_active
                FROM public.departments
                WHERE id = ?
                """,
                Boolean.class,
                id
        );

        assertEquals(Boolean.FALSE, active);
    }

    @Test
    @DisplayName("14 - Reactivate department")
    void shouldReactivateDepartment() throws Exception {

        Long id = createDepartment(
                uniqueCode(),
                "Inactive Department",
                null
        );

        mockMvc.perform(
                delete(BASE_URL + "/" + id)
                        .header(
                                "Authorization",
                                bearer(hrToken)
                        )
        )
                .andExpect(status().isNoContent());

        mockMvc.perform(
                patch(BASE_URL + "/" + id + "/activate")
                        .header(
                                "Authorization",
                                bearer(hrToken)
                        )
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.active")
                        .value(true));
    }

    @Test
    @DisplayName("15 - Reject deactivation with active children")
    void shouldRejectDeactivationWithChildren()
            throws Exception {

        Long parentId = createDepartment(
                uniqueCode(),
                "Active Parent",
                null
        );

        createDepartment(
                uniqueCode(),
                "Active Child",
                parentId
        );

        mockMvc.perform(
                delete(BASE_URL + "/" + parentId)
                        .header(
                                "Authorization",
                                bearer(hrToken)
                        )
        )
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(
                        "Department contains active subdepartments"
                ));
    }

    @Test
    @DisplayName("16 - Reject deactivation with active employees")
    void shouldRejectDeactivationWithEmployees()
            throws Exception {

        Long id = createDepartment(
                uniqueCode(),
                "Employee Department",
                null
        );

        String employeeCode = uniqueCode();

        jdbcTemplate.update(
                """
                INSERT INTO public.employees (
                    employee_id,
                    first_name,
                    last_name,
                    email,
                    date_of_joining,
                    department_id,
                    employment_status
                )
                VALUES (?, ?, ?, ?, CURRENT_DATE, ?, 'ACTIVE')
                """,
                employeeCode,
                "Test",
                "Employee",
                employeeCode + "@example.com",
                id
        );

        mockMvc.perform(
                delete(BASE_URL + "/" + id)
                        .header(
                                "Authorization",
                                bearer(hrToken)
                        )
        )
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(
                        "Department contains active employees"
                ));
    }

    @Test
    @DisplayName("17 - Reject deactivation with active positions")
    void shouldRejectDeactivationWithPositions()
            throws Exception {

        Long id = createDepartment(
                uniqueCode(),
                "Position Department",
                null
        );

        jdbcTemplate.update(
                """
                INSERT INTO public.positions (
                    position_code,
                    title,
                    department_id,
                    is_active
                )
                VALUES (?, ?, ?, TRUE)
                """,
                uniqueCode(),
                "Software Developer",
                id
        );

        mockMvc.perform(
                delete(BASE_URL + "/" + id)
                        .header(
                                "Authorization",
                                bearer(hrToken)
                        )
        )
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(
                        "Department contains active positions"
                ));
    }

    @Test
    @DisplayName("18 - Manager can view departments")
    void shouldAllowManagerRead() throws Exception {

        mockMvc.perform(
                get(BASE_URL)
                        .header(
                                "Authorization",
                                bearer(managerToken)
                        )
        )
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("19 - Manager cannot create department")
    void shouldRejectManagerCreate() throws Exception {

        mockMvc.perform(
                post(BASE_URL)
                        .header(
                                "Authorization",
                                bearer(managerToken)
                        )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                departmentBody(
                                        uniqueCode(),
                                        "Unauthorized Department",
                                        null
                                )
                        )
        )
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("20 - Employee can view departments")
    void shouldAllowEmployeeRead() throws Exception {

        mockMvc.perform(
                get(BASE_URL)
                        .header(
                                "Authorization",
                                bearer(employeeToken)
                        )
        )
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("21 - Employee cannot update department")
    void shouldRejectEmployeeUpdate() throws Exception {

        Long id = createDepartment(
                uniqueCode(),
                "Protected Department",
                null
        );

        mockMvc.perform(
                put(BASE_URL + "/" + id)
                        .header(
                                "Authorization",
                                bearer(employeeToken)
                        )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                updateBody(
                                        "Unauthorized Update",
                                        null
                                )
                        )
        )
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("22 - Reject unauthenticated request")
    void shouldRejectUnauthenticatedRequest()
            throws Exception {

        mockMvc.perform(get(BASE_URL))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("23 - Reject invalid JWT")
    void shouldRejectInvalidJwt() throws Exception {

        mockMvc.perform(
                get(BASE_URL)
                        .header(
                                "Authorization",
                                "Bearer invalid-token"
                        )
        )
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("24 - Concurrent duplicate creation")
    void shouldPreventConcurrentDuplicateCreation()
            throws Exception {

        String code = uniqueCode();

        String body = departmentBody(
                code,
                "Concurrent Department",
                null
        );

        ExecutorService executor =
                Executors.newFixedThreadPool(2);

        CountDownLatch ready = new CountDownLatch(2);

        CountDownLatch start = new CountDownLatch(1);

        Callable<Integer> task = () -> {

            ready.countDown();

            if (!start.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException(
                        "Concurrent test start timed out"
                );
            }

            return mockMvc.perform(
                    post(BASE_URL)
                            .header(
                                    "Authorization",
                                    bearer(hrToken)
                            )
                            .contentType(
                                    MediaType.APPLICATION_JSON
                            )
                            .content(body)
            )
                    .andReturn()
                    .getResponse()
                    .getStatus();
        };

        try {

            Future<Integer> first =
                    executor.submit(task);

            Future<Integer> second =
                    executor.submit(task);

            assertTrue(
                    ready.await(10, TimeUnit.SECONDS)
            );

            start.countDown();

            int firstStatus =
                    first.get(30, TimeUnit.SECONDS);

            int secondStatus =
                    second.get(30, TimeUnit.SECONDS);

            List<Integer> statuses = List.of(
                    firstStatus,
                    secondStatus
            );

            assertTrue(statuses.contains(201));
            assertTrue(statuses.contains(409));

            Integer count = jdbcTemplate.queryForObject(
                    """
                    SELECT COUNT(*)
                    FROM public.departments
                    WHERE department_code = ?
                    """,
                    Integer.class,
                    code
            );

            assertEquals(1, count);

        } finally {

            start.countDown();
            executor.shutdownNow();
        }
    }
}
