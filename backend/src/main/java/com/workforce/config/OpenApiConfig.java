package com.workforce.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {
    private static final String BEARER = "bearerAuth";

    @Bean
    OpenAPI workforceOpenApi() {
        return new OpenAPI()
                .info(new Info().title("Workforce Management API").version("v1")
                        .description("Sign in to obtain a JWT. Employee, manager, and HR permissions still apply in Swagger UI."))
                .components(new Components().addSecuritySchemes(BEARER,
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER));
    }

    @Bean
    OpenApiCustomizer publicApiOperations() {
        return api -> {
            var login = api.getPaths().get("/api/v1/auth/login");
            var health = api.getPaths().get("/api/v1/health");
            if (login != null && login.getPost() != null) {
                login.getPost().setSecurity(List.of());
            }
            if (health != null && health.getGet() != null) {
                health.getGet().setSecurity(List.of());
            }
        };
    }
}
