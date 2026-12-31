package com.polar.hrms.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.Contact;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI openAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Polar HRMS API")
                        .version("1.0.0")
                        .description("Multi-tenant SaaS HR platform for Indian businesses")
                        .contact(new Contact()
                                .name("Polar")
                                .email("support@polar.com")));
    }
}