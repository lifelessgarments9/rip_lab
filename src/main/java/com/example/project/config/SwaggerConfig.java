package com.example.project.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SwaggerConfig {

    @Bean
    OpenAPI groceryStoreOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Grocery Store API")
                .description("Products, warehouse inventory, shopping carts, and orders")
                .version("1.0"));
    }
}
