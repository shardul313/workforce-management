package com.workforce.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class BaseIntegrationTest {

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @DynamicPropertySource
    static void configureProperties(
            DynamicPropertyRegistry registry
    ) {

        String url =
                "jdbc:postgresql://localhost:5432/workforce_test_db";

        registry.add("spring.datasource.url", () -> url);

        registry.add("spring.datasource.username",
                () -> "workforce_user");

        registry.add("spring.datasource.password",
                () -> "12345678");

        registry.add("spring.flyway.url", () -> url);

        registry.add("spring.flyway.user",
                () -> "workforce_user");

        registry.add("spring.flyway.password",
                () -> "12345678");

        registry.add("spring.flyway.baseline-on-migrate",
                () -> false);

        registry.add("app.jwt.secret",
                () -> "MDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTIzNDU2Nzg5MDE=");

        registry.add("app.jwt.expiration",
                () -> 3600);

        registry.add("app.jwt.issuer",
                () -> "workforce-management");

        registry.add("app.seed.enabled",
                () -> true);

        registry.add("app.seed.password",
                () -> "12345678");
    }
}