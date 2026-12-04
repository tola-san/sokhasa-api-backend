package com.sokhasaclinic.clinicbackend.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.Filter;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

/**
 * Access rules of the product catalogue: public reads (PR-16), ADMIN-only editing (PR-02) and the
 * stock switch shared with RECEPTION (PR-21). No controllers are loaded, so a request that passes
 * security gets 404 from MVC.
 */
@SpringJUnitWebConfig(ProductSecurityTests.WebConfig.class)
@TestPropertySource(properties = "spring.security.oauth2.resourceserver.jwt.issuer-uri=https://issuer.example/realms/clinic")
class ProductSecurityTests {

    private static final String PRODUCT = "/api/v1/admin/products/3f1c2a4e-8b7d-4c1a-9e2f-5d6b7a8c9d01";
    private static final String STOCK = "/api/v1/admin/product-stock";

    private MockMvc mvc;

    @BeforeEach
    void setUp(@Autowired WebApplicationContext context,
            @Autowired @Qualifier("springSecurityFilterChain") Filter security) {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(security).build();
    }

    @Test
    void guestsReadTheCatalogueButCannotWrite() throws Exception {
        mvc.perform(get("/api/v1/public/products?lang=en")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/public/products/kinal-500mg?lang=en")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/public/product-categories?lang=en")).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/public/products")).andExpect(status().isUnauthorized());
        mvc.perform(get(STOCK)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/products")).andExpect(status().isUnauthorized());
    }

    @Test
    void onlyAdminsEditProductsAndCategories() throws Exception {
        String reception = "Bearer receptionist";
        mvc.perform(get("/api/v1/admin/products").header("Authorization", reception)).andExpect(status().isForbidden());
        mvc.perform(put(PRODUCT).header("Authorization", reception)).andExpect(status().isForbidden());
        mvc.perform(patch(PRODUCT + "/activate").header("Authorization", reception)).andExpect(status().isForbidden());
        mvc.perform(put(PRODUCT + "/image").header("Authorization", reception)).andExpect(status().isForbidden());
        mvc.perform(delete("/api/v1/admin/product-categories/x").header("Authorization", reception))
                .andExpect(status().isForbidden());

        String admin = "Bearer administrator";
        mvc.perform(get("/api/v1/admin/products").header("Authorization", admin)).andExpect(status().isNotFound());
        mvc.perform(put(PRODUCT).header("Authorization", admin)).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/admin/product-categories").header("Authorization", admin))
                .andExpect(status().isNotFound());
    }

    @Test
    void receptionAndAdminShareTheStockSwitch() throws Exception {
        for (String token : List.of("receptionist", "administrator")) {
            String bearer = "Bearer " + token;
            mvc.perform(get(STOCK).header("Authorization", bearer)).andExpect(status().isNotFound());
            mvc.perform(put(STOCK + "/3f1c2a4e-8b7d-4c1a-9e2f-5d6b7a8c9d01").header("Authorization", bearer))
                    .andExpect(status().isNotFound());
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    @EnableWebMvc
    @EnableWebSecurity
    @Import(SecurityConfig.class)
    static class WebConfig {
        @Bean
        JwtDecoder jwtDecoder() {
            return token -> {
                String role = switch (token) {
                    case "administrator" -> "ADMIN";
                    case "receptionist" -> "RECEPTION";
                    default -> throw new BadJwtException("Invalid test token");
                };
                return Jwt.withTokenValue(token)
                        .header("alg", "RS256")
                        .subject(token)
                        .claim("realm_access", Map.of("roles", List.of(role)))
                        .build();
            };
        }
    }
}
