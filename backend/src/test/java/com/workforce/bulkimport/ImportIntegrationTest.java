package com.workforce.bulkimport;

import com.jayway.jsonpath.JsonPath;
import com.workforce.config.BaseIntegrationTest;
import org.junit.jupiter.api.*;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.UUID;

import static org.hamcrest.Matchers.endsWith;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ImportIntegrationTest extends BaseIntegrationTest {
    private static final String API = "/api/v1/imports";
    private static final String HEADER = "employeeId,firstName,lastName,email,dateOfJoining,departmentId";
    private String prefix;
    private String hr;
    private Long uploader;
    private Long department;

    @BeforeEach
    void setUp() throws Exception {
        prefix = "IMP_" + UUID.randomUUID().toString().substring(0, 8).toUpperCase() + "_";
        department = jdbcTemplate.queryForObject("SELECT department_id FROM employees WHERE employee_id='EMP004'", Long.class);
        Long owner = jdbcTemplate.queryForObject("""
                INSERT INTO employees(employee_id, first_name, last_name, email, date_of_joining, department_id)
                VALUES (?, 'Import', 'Administrator', ?, ?, ?) RETURNING id
                """, Long.class, prefix + "ADMIN", prefix + "admin@example.com", LocalDate.of(2025, 1, 1), department);
        uploader = jdbcTemplate.queryForObject("""
                INSERT INTO users(employee_id, username, password_hash)
                SELECT ?, ?, password_hash FROM users WHERE username = 'hradmin' RETURNING id
                """, Long.class, owner, prefix + "admin");
        jdbcTemplate.update("INSERT INTO user_roles(user_id, role_id) SELECT ?, id FROM roles WHERE role_name = 'HR_ADMIN'", uploader);
        hr = login(prefix + "admin");
    }

    @AfterEach
    void removeFixtures() {
        if (uploader == null) return;
        String jobs = "SELECT id FROM import_jobs WHERE uploaded_by = ?";
        jdbcTemplate.update("DELETE FROM import_errors WHERE job_id IN (" + jobs + ")", uploader);
        jdbcTemplate.update("DELETE FROM import_job_rows WHERE job_id IN (" + jobs + ")", uploader);
        jdbcTemplate.update("DELETE FROM import_jobs WHERE uploaded_by = ?", uploader);
        jdbcTemplate.update("DELETE FROM leave_balances WHERE employee_id IN "
                + "(SELECT id FROM employees WHERE starts_with(employee_id, ?))", prefix);
        jdbcTemplate.update("DELETE FROM user_roles WHERE user_id = ?", uploader);
        jdbcTemplate.update("DELETE FROM users WHERE id = ?", uploader);
        jdbcTemplate.update("DELETE FROM employees WHERE starts_with(employee_id, ?)", prefix);
    }

    @Test
    void acceptsUploadAndCompletesUsingExistingEmployeeRules() throws Exception {
        long id = queue("employees.csv", HEADER + "\r\n" + row("NEW", "Pat", department) + "\r\n");
        MvcResult result = await(id, "COMPLETED");
        assertEquals(1, count(result, "totalRows"));
        assertEquals(1, count(result, "processedRows"));
        assertEquals(1, count(result, "successfulRows"));
        assertEquals(0, count(result, "failedRows"));
        Long employee = jdbcTemplate.queryForObject("SELECT id FROM employees WHERE employee_id = ?", Long.class, prefix + "NEW");
        assertEquals(employee, jdbcTemplate.queryForObject(
                "SELECT imported_employee_id FROM import_job_rows WHERE job_id = ?", Long.class, id));
        assertTrue(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM leave_balances WHERE employee_id = ?", Integer.class, employee) > 0);
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT count(*) FROM import_job_payloads WHERE job_id = ?", Integer.class, id));
        mockMvc.perform(get(API + "/jobs").header("Authorization", bearer(hr)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].id").value(id));
    }

    @Test
    void importsValidRowsAndReportsFailuresWithoutExposingOriginalData() throws Exception {
        String csv = HEADER + "\n" + row("GOOD", "Pat", department) + "\n"
                + row("GOOD", "Duplicate", department) + "\n"
                + row("BAD_DEPT", "Rae", Long.MAX_VALUE) + "\n"
                + prefix + "SHORT,Missing";
        long id = queue("partial.csv", csv);
        MvcResult result = await(id, "COMPLETED_WITH_ERRORS");
        assertEquals(4, count(result, "totalRows"));
        assertEquals(4, count(result, "processedRows"));
        assertEquals(1, count(result, "successfulRows"));
        assertEquals(3, count(result, "failedRows"));
        mockMvc.perform(get(API + "/jobs/" + id + "/errors?size=2").header("Authorization", bearer(hr)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.content[0].rowNumber").value(3))
                .andExpect(jsonPath("$.data.content[0].code").value("CONFLICT"))
                .andExpect(jsonPath("$.data.content[0].originalData").doesNotExist())
                .andExpect(jsonPath("$.data.content[1].rowNumber").value(4));
        mockMvc.perform(get(API + "/jobs/" + id + "/errors?page=1&size=2").header("Authorization", bearer(hr)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].rowNumber").value(5))
                .andExpect(jsonPath("$.data.content[0].reason").value("Column count does not match the CSV header"));
    }

    @Test
    void handlesUtf8BomEscapedQuotesAndMultilineFields() throws Exception {
        String csv = "\uFEFF" + HEADER + ",address\r\n"
                + row("QUOTED", "\"Pat, \"\"P\"\"\"", department) + ",\"Street 1\r\nStreet 2\"\r\n"
                + row("AFTER", "Sam", department) + ",\r\n";
        long id = queue("quoted.csv", csv);
        assertEquals(2, count(await(id, "COMPLETED"), "successfulRows"));
        assertEquals("Pat, \"P\"", jdbcTemplate.queryForObject(
                "SELECT first_name FROM employees WHERE employee_id = ?", String.class, prefix + "QUOTED"));
        assertEquals("Street 1\nStreet 2", jdbcTemplate.queryForObject(
                "SELECT address FROM employees WHERE employee_id = ?", String.class, prefix + "QUOTED"));
        assertEquals(java.util.List.of(2, 4), jdbcTemplate.queryForList(
                "SELECT row_number FROM import_job_rows WHERE job_id = ? ORDER BY row_number", Integer.class, id));
    }

    @Test
    void failsMalformedFilesWithoutCreatingAnyEmployees() throws Exception {
        long id = queue("bad-header.csv", "employeeId,email\nID,user@example.com");
        MvcResult badHeader = await(id, "FAILED");
        assertEquals(0, count(badHeader, "processedRows"));
        assertTrue(JsonPath.<String>read(badHeader.getResponse().getContentAsString(), "$.data.errorMessage").contains("headers"));

        long badQuote = queue("bad-quote.csv", HEADER + "\n" + row("PREVIOUS", "Pat", department) + "\n"
                + prefix + "BAD,\"unclosed");
        await(badQuote, "FAILED");
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT count(*) FROM employees WHERE employee_id = ?", Integer.class, prefix + "PREVIOUS"));
    }

    @Test
    void requiresHrAndKeepsAnotherAdministratorsJobsPrivate() throws Exception {
        long id = queue("private.csv", HEADER + "\n" + row("PRIVATE", "Pat", department));
        await(id, "COMPLETED");
        String otherHr = login("hradmin");
        String manager = login("manager2");
        mockMvc.perform(get(API + "/jobs")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(API + "/jobs").header("Authorization", bearer(manager))).andExpect(status().isForbidden());
        mockMvc.perform(get(API + "/jobs/" + id).header("Authorization", bearer(otherHr))).andExpect(status().isNotFound());
        mockMvc.perform(get(API + "/jobs/" + id + "/errors").header("Authorization", bearer(otherHr))).andExpect(status().isNotFound());
        mockMvc.perform(multipart(API + "/employees").file(file("denied.csv", HEADER))
                .header("Authorization", bearer(manager))).andExpect(status().isForbidden());
    }

    @Test
    void publishesTemplateAndRejectsInvalidFileSizeOrName() throws Exception {
        mockMvc.perform(get(API + "/employees/template").header("Authorization", bearer(hr)))
                .andExpect(status().isOk()).andExpect(header().string("Content-Disposition", endsWith("employee-import-template.csv")))
                .andExpect(content().string(org.hamcrest.Matchers.startsWith(HEADER)));
        mockMvc.perform(multipart(API + "/employees").file(file("employees.xlsx", HEADER))
                .header("Authorization", bearer(hr))).andExpect(status().isBadRequest());
        mockMvc.perform(multipart(API + "/employees").file(file("empty.csv", ""))
                .header("Authorization", bearer(hr))).andExpect(status().isBadRequest());
        mockMvc.perform(multipart(API + "/employees").file(file("too-large.csv", "x".repeat(1048577)))
                .header("Authorization", bearer(hr))).andExpect(status().isBadRequest());
    }

    @Test
    void resumesAProcessingJobFromItsNextRowWithoutRecreatingTheFirstEmployee() throws Exception {
        long id = queue("resume.csv", HEADER + "\n" + row("FIRST", "Pat", department));
        await(id, "COMPLETED");

        String originalData = """
                {"number":3,"wrongColumnCount":false,"values":{
                  "employeeId":"%sSECOND","firstName":"Rae","lastName":"Employee",
                  "email":"%ssecond@example.com","dateOfJoining":"2026-01-05","departmentId":"%d"}}
                """.formatted(prefix, prefix, department);
        jdbcTemplate.update("""
                WITH resumed AS (
                    UPDATE import_jobs SET status = 'PROCESSING', total_rows = 2, completed_at = NULL
                    WHERE id = ? RETURNING id
                )
                INSERT INTO import_job_rows(job_id, row_number, original_data)
                SELECT id, 3, CAST(? AS jsonb) FROM resumed
                """, id, originalData);

        MvcResult resumed = await(id, "COMPLETED");
        assertEquals(2, count(resumed, "processedRows"));
        assertEquals(2, count(resumed, "successfulRows"));
        assertEquals(2, jdbcTemplate.queryForObject(
                "SELECT count(*) FROM employees WHERE employee_id IN (?, ?)", Integer.class,
                prefix + "FIRST", prefix + "SECOND"));
    }

    private MvcResult await(long id, String expected) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        String status = "";
        while (System.nanoTime() < deadline) {
            MvcResult result = mockMvc.perform(get(API + "/jobs/" + id).header("Authorization", bearer(hr)))
                    .andExpect(status().isOk()).andReturn();
            status = JsonPath.read(result.getResponse().getContentAsString(), "$.data.status");
            if (!status.equals("QUEUED") && !status.equals("PROCESSING")) {
                assertEquals(expected, status, result.getResponse().getContentAsString());
                return result;
            }
            Thread.sleep(125);
        }
        throw new AssertionError("Import did not finish. Last status was " + status);
    }

    private long queue(String name, String csv) throws Exception {
        MvcResult response = mockMvc.perform(multipart(API + "/employees").file(file(name, csv))
                .header("Authorization", bearer(hr))).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.status").value("QUEUED")).andReturn();
        Number id = JsonPath.read(response.getResponse().getContentAsString(), "$.data.id");
        assertEquals(API + "/jobs/" + id, response.getResponse().getHeader("Location"));
        return id.longValue();
    }

    private int count(MvcResult result, String name) throws Exception {
        Number value = JsonPath.read(result.getResponse().getContentAsString(), "$.data." + name);
        return value.intValue();
    }

    private String row(String suffix, String firstName, Long departmentId) {
        return prefix + suffix + "," + firstName + ",Employee," + prefix + suffix + "@example.com,2026-01-05," + departmentId;
    }

    private MockMultipartFile file(String name, String contents) {
        return new MockMultipartFile("file", name, "text/csv", contents.getBytes(StandardCharsets.UTF_8));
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