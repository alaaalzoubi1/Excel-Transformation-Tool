package com.example.Excel.Transformation.infrastructure.config;



import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    @Value("${server.port:8080}")
    private int serverPort;

    @Bean
    public OpenAPI excelTransformOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Excel Transform Service API")
                        .description("""
                                A Spring Boot + Apache Camel service that transforms Excel files (.xlsx / .xls)
                                into structured JSON records.
                                
                                **Supports:**
                                - Horizontal and Vertical reading modes
                                - Sheet selection by name or index
                                - Field filtering via requiredFieldsIndices
                                - Empty-row skipping
                                """)
                        .version("1.0.0")
                        .contact(new Contact()
                                .name("Backend Engineering")
                                .email("engineering@exceltransform.com"))
                        .license(new License().name("MIT")))
                .servers(List.of(
                        new Server()
                                .url("http://localhost:" + serverPort)
                                .description("Local Development")));
    }
}
