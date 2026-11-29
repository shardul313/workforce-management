package com.workforce.reporting;

import com.jayway.jsonpath.JsonPath;
import com.workforce.config.BaseIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.ResultActions;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ReportingIntegrationTest extends BaseIntegrationTest {
    private static final String BASE = "/api/v1/reporting";
    private String hr, manager, employee;
    private Long hrId, m1, m2, e1, e2, e3, department;

    @BeforeEach
    void setUp() throws Exception {
        hr = login("hradmin");
        manager = login("manager2");
        employee = login("employee1");
        hrId = id("EMP001"); m1 = id("EMP002"); m2 = id("EMP003");
        e1 = id("EMP004"); e2 = id("EMP005"); e3 = id("EMP006");
        department = jdbcTemplate.queryForObject("SELECT department_id FROM employees WHERE id=?", Long.class, e1);
    }

    private String login(String username) throws Exception {
        return JsonPath.read(mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"username":"%s","password":"12345678"}
                        """.formatted(username)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.accessToken");
    }

    private Long id(String code) {
        return jdbcTemplate.queryForObject("SELECT id FROM employees WHERE employee_id=?", Long.class, code);
    }

    private Long version(Long id) {
        return jdbcTemplate.queryForObject("SELECT version FROM employees WHERE id=?", Long.class, id);
    }

    private Long managerOf(Long id) {
        return jdbcTemplate.queryForObject("SELECT manager_id FROM employees WHERE id=?", Long.class, id);
    }

    private ResultActions read(String token, String path) throws Exception {
        return mockMvc.perform(get(BASE + path).header("Authorization", "Bearer " + token));
    }

    private String path(Long id, String suffix) {
        return "/employees/" + id + "/" + suffix;
    }

    private ResultActions assign(String token, Long target, Long managerId, Long version) throws Exception {
        return mockMvc.perform(patch(BASE + path(target, "manager"))
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"managerId":%s,"version":%s}
                        """.formatted(managerId, version)));
    }

    private List<Long> ids(ResultActions result) throws Exception {
        List<Number> values = JsonPath.read(result.andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.data[*].id");
        return values.stream()
        .map(value -> Objects.requireNonNull(value).longValue())
        .toList();
    }

    private Long fixture(Long managerId, boolean active, boolean managerRole) throws Exception {
        String key = UUID.randomUUID().toString().replace("-", "");
        String code = "RPT_" + key.substring(0, 20);
        String body = """
                {"employeeId":"%s","firstName":"Reporting","lastName":"Test",
                "email":"%s@example.com","dateOfJoining":"2026-01-01",
                "departmentId":%s,"managerId":%s,"positionId":null,
                "employmentStatus":"%s"}
                """.formatted(code, key, department, managerId, active ? "ACTIVE" : "INACTIVE");
        Number result = JsonPath.read(mockMvc.perform(post("/api/v1/employees")
                .header("Authorization", "Bearer " + hr).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.data.id");
        Long id = result.longValue();
        if (managerRole) {
            Long userId = jdbcTemplate.queryForObject("""
                    INSERT INTO users(employee_id,username,password_hash,is_enabled)
                    VALUES (?,?,?,?) RETURNING id
                    """, Long.class, id, "rpt_" + key, new BCryptPasswordEncoder(12).encode("12345678"), active);
            jdbcTemplate.update("INSERT INTO user_roles(user_id,role_id) SELECT ?,id FROM roles WHERE role_name='MANAGER'", userId);
        }
        return id;
    }

    @Test void directReports() throws Exception {
        Long root = fixture(null,true,true);
        Long child = fixture(root,true,true);
        fixture(child,true,false);
        assertEquals(List.of(child), ids(read(hr,path(root,"direct-reports"))));
    }
    @Test void indirectReports() throws Exception {
        Long root = fixture(null,true,true), child = fixture(root,true,true), leaf = fixture(child,true,false);
        assertEquals(List.of(leaf), ids(read(hr,path(root,"indirect-reports"))));
    }
    @Test void allReports() throws Exception {
        Long root = fixture(null,true,true), child = fixture(root,true,true), leaf = fixture(child,true,false);
        assertEquals(List.of(child,leaf), ids(read(hr,path(root,"all-reports"))));
    }
    @Test void reportingChain() throws Exception {
        assertEquals(List.of(m2,m1,hrId), ids(read(hr,path(e1,"chain"))));
    }
    @Test void organizationTree() throws Exception {
        List<Number> roots = JsonPath.read(read(hr,"/organization-tree").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.data[*].id");
        assertTrue(roots.stream().anyMatch(n -> n.longValue()==hrId));
    }
    @Test void employeeSubtree() throws Exception {
        Long root = fixture(null,true,true), child = fixture(root,true,true), leaf = fixture(child,true,false);
        read(hr,path(root,"tree")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(root.intValue()))
                .andExpect(jsonPath("$.data.children[0].id").value(child.intValue()))
                .andExpect(jsonPath("$.data.children[0].children[0].id").value(leaf.intValue()));
    }
    @Test void managerOwnTeam() throws Exception {
        read(manager,"/my-team").andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value(m2.intValue()));
        List<Long> reports = ids(read(manager,path(m2,"all-reports")));
        assertTrue(reports.containsAll(List.of(e1,e2)));
        assertFalse(reports.contains(e3));
    }
    @Test void employeeOwnChain() throws Exception {
        assertEquals(List.of(m2,m1,hrId),ids(read(employee,"/my-chain")));
    }
    @Test void eligibleManagers() throws Exception {
        assertTrue(ids(read(hr,"/eligible-managers/"+e1)).containsAll(List.of(m1,m2,hrId)));
    }
    @Test void excludeSelf() throws Exception {
        assertFalse(ids(read(hr,"/eligible-managers/"+m1)).contains(m1));
    }
    @Test void excludeDescendants() throws Exception {
        Long root=fixture(null,true,true), child=fixture(root,true,true), grandchild=fixture(child,true,true);
        List<Long> candidates=ids(read(hr,"/eligible-managers/"+root));
        assertFalse(candidates.contains(child)); assertFalse(candidates.contains(grandchild));
    }
    @Test void excludeInactiveManagers() throws Exception {
        Long inactive=fixture(null,false,true);
        assertFalse(ids(read(hr,"/eligible-managers/"+e1)).contains(inactive));
    }
    @Test void assignManager() throws Exception {
        Long target=fixture(null,true,false);
        assign(hr,target,m2,version(target)).andExpect(status().isOk());
        assertEquals(m2,managerOf(target));
    }
    @Test void changeManager() throws Exception {
        Long target=fixture(m2,true,false), oldVersion=version(target);
        assign(hr,target,m1,oldVersion).andExpect(status().isOk());
        assertEquals(m1,managerOf(target)); assertEquals(oldVersion+1,version(target));
    }
    @Test void removeManager() throws Exception {
        Long target=fixture(m2,true,false);
        assign(hr,target,null,version(target)).andExpect(status().isOk());
        assertNull(managerOf(target));
    }
    @Test void rejectSelfReporting() throws Exception {
        Long target=fixture(null,true,true);
        assign(hr,target,target,version(target)).andExpect(status().isBadRequest());
        assertNull(managerOf(target));
    }
    @Test void rejectTwoEmployeeCycle() throws Exception {
        Long a=fixture(null,true,true), b=fixture(a,true,true);
        assign(hr,a,b,version(a)).andExpect(status().isBadRequest());
        assertNull(managerOf(a)); assertEquals(a,managerOf(b));
    }
    @Test void rejectMultiLevelCycle() throws Exception {
        Long a=fixture(null,true,true), b=fixture(a,true,true), c=fixture(b,true,true);
        assign(hr,a,c,version(a)).andExpect(status().isBadRequest());
        assertNull(managerOf(a)); assertEquals(a,managerOf(b)); assertEquals(b,managerOf(c));
    }
    @Test void rejectInactiveManager() throws Exception {
        Long target=fixture(null,true,false), inactive=fixture(null,false,true);
        assign(hr,target,inactive,version(target)).andExpect(status().isBadRequest());
    }
    @Test void rejectNonManager() throws Exception {
        Long target=fixture(null,true,false);
        assign(hr,target,e1,version(target)).andExpect(status().isBadRequest());
    }
    @Test void rejectInactiveTarget() throws Exception {
        Long target=fixture(null,false,false);
        assign(hr,target,m1,version(target)).andExpect(status().isBadRequest());
    }
    @Test void rejectMissingEmployee() throws Exception {
        assign(hr,Long.MAX_VALUE,m1,0L).andExpect(status().isNotFound());
    }
    @Test void rejectMissingManager() throws Exception {
        Long target=fixture(null,true,false);
        assign(hr,target,Long.MAX_VALUE,version(target)).andExpect(status().isNotFound());
    }
    @Test void rejectStaleVersion() throws Exception {
        Long target=fixture(null,true,false), old=version(target);
        assign(hr,target,m1,old).andExpect(status().isOk());
        assign(hr,target,m2,old).andExpect(status().isConflict());
        assertEquals(m1,managerOf(target));
    }
    @Test void rejectUnrelatedHierarchy() throws Exception {
        for(String suffix:List.of("tree","direct-reports","indirect-reports","all-reports","chain"))
            read(manager,path(e3,suffix)).andExpect(status().isForbidden());
    }
    @Test void rejectManagerOrganization() throws Exception {
        read(manager,"/organization-tree").andExpect(status().isForbidden());
        read(manager,"/eligible-managers/"+e1).andExpect(status().isForbidden());
    }
    @Test void rejectEmployeeTeam() throws Exception {
        read(employee,"/my-team").andExpect(status().isForbidden());
        read(employee,path(e1,"tree")).andExpect(status().isForbidden());
        read(employee,path(e3,"chain")).andExpect(status().isForbidden());
    }
    @Test void rejectEmployeeAssignment() throws Exception {
        assign(employee,e1,m1,version(e1)).andExpect(status().isForbidden());
    }
    @Test void rejectManagerAssignment() throws Exception {
        assign(manager,e1,m1,version(e1)).andExpect(status().isForbidden());
    }
    @Test void hidePersonalFields() throws Exception {
        read(manager,path(m2,"direct-reports")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(org.hamcrest.Matchers.greaterThan(0)))
                .andExpect(jsonPath("$.data[*].address").isEmpty())
                .andExpect(jsonPath("$.data[*].phoneNumber").isEmpty())
                .andExpect(jsonPath("$.data[*].email").isEmpty());
        read(employee,"/my-chain").andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].address").isEmpty());
    }
    @Test void rejectUnauthenticated() throws Exception {
        mockMvc.perform(get(BASE+"/my-chain")).andExpect(status().isUnauthorized());
    }
    @Test void preventConcurrentCircularAssignments() throws Exception {
        Long a=fixture(null,true,true), b=fixture(null,true,true);
        Long av=version(a), bv=version(b);
        ExecutorService executor=Executors.newFixedThreadPool(2);
        CountDownLatch ready=new CountDownLatch(2), start=new CountDownLatch(1);
        try {
            Future<Integer> first=executor.submit(() -> concurrentAssign(a,b,av,ready,start));
            Future<Integer> second=executor.submit(() -> concurrentAssign(b,a,bv,ready,start));
            assertTrue(ready.await(10,TimeUnit.SECONDS));
            start.countDown();
            List<Integer> statuses=new ArrayList<>(List.of(first.get(30,TimeUnit.SECONDS),second.get(30,TimeUnit.SECONDS)));
            Collections.sort(statuses);
            assertEquals(List.of(200,400),statuses);
            Long am=managerOf(a), bm=managerOf(b);
            assertTrue((Objects.equals(am,b)&&bm==null)||(Objects.equals(bm,a)&&am==null));
        } finally { start.countDown(); executor.shutdownNow(); }
    }
    private int concurrentAssign(Long target,Long managerId,Long version,CountDownLatch ready,CountDownLatch start) throws Exception {
        ready.countDown();
        if(!start.await(10,TimeUnit.SECONDS)) throw new IllegalStateException("Start timeout");
        return assign(hr,target,managerId,version).andReturn().getResponse().getStatus();
    }
}
