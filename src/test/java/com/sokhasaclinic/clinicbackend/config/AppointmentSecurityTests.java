package com.sokhasaclinic.clinicbackend.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
 * Access rules of the appointment contract (approved November 18, 2026): guests may book, ADMIN and
 * RECEPTION share the reception routes (AP-07), and the rest of /admin stays ADMIN only. No
 * controllers are loaded, so a request that passes security gets 404 from MVC.
 */
@SpringJUnitWebConfig(AppointmentSecurityTests.WebConfig.class)
@TestPropertySource(properties = "spring.security.oauth2.resourceserver.jwt.issuer-uri=https://issuer.example/realms/clinic")
class AppointmentSecurityTests {

    private static final String APPOINTMENT = "/api/v1/admin/appointments/3f1c2a4e-8b7d-4c1a-9e2f-5d6b7a8c9d01";

    private MockMvc mvc;

    @BeforeEach
    void setUp(@Autowired WebApplicationContext context,
            @Autowired @Qualifier("springSecurityFilterChain") Filter security) {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(security).build();
    }

    @Test
    void guestsCanBookAndReadPeriods() throws Exception {
        mvc.perform(post("/api/v1/public/appointments")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/public/booking-periods")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/public/booking-slots")).andExpect(status().isNotFound());
    }

    @Test
    void guestsCannotUseReceptionRoutes() throws Exception {
        mvc.perform(get("/api/v1/admin/appointments")).andExpect(status().isUnauthorized());
        mvc.perform(patch(APPOINTMENT + "/confirm")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/dashboard/summary")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/dashboard/stats")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/dashboard/doctors-today")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/doctors")).andExpect(status().isUnauthorized());
    }

    @Test
    void receptionAndAdminShareTheReceptionRoutes() throws Exception {
        for (String token : List.of("receptionist", "administrator")) {
            String bearer = "Bearer " + token;
            mvc.perform(get("/api/v1/admin/appointments").header("Authorization", bearer)).andExpect(status().isNotFound());
            mvc.perform(get(APPOINTMENT).header("Authorization", bearer)).andExpect(status().isNotFound());
            mvc.perform(patch(APPOINTMENT + "/arrive").header("Authorization", bearer)).andExpect(status().isNotFound());
            mvc.perform(get("/api/v1/admin/dashboard/summary").header("Authorization", bearer)).andExpect(status().isNotFound());
            mvc.perform(get("/api/v1/admin/dashboard/stats").header("Authorization", bearer)).andExpect(status().isNotFound());
            mvc.perform(get("/api/v1/admin/dashboard/doctors-today").header("Authorization", bearer))
                    .andExpect(status().isNotFound());
            mvc.perform(get("/api/v1/admin/doctors").header("Authorization", bearer)).andExpect(status().isNotFound());
        }
    }

    @Test
    void receptionStillCannotUseOtherAdminRoutes() throws Exception {
        mvc.perform(get("/api/v1/admin/services/3f1c2a4e-8b7d-4c1a-9e2f-5d6b7a8c9d01").header("Authorization", "Bearer receptionist"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/doctors/new").header("Authorization", "Bearer receptionist"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/dashboard").header("Authorization", "Bearer receptionist"))
                .andExpect(status().isForbidden());
    }

    /** RB-01: reception-entered bookings are RECEPTION only; admin keeps the other appointment routes. */
    @Test
    void onlyReceptionCanEnterABooking() throws Exception {
        String route = "/api/v1/admin/appointments";
        mvc.perform(post(route).header("Authorization", "Bearer receptionist")).andExpect(status().isNotFound());
        mvc.perform(post(route).header("Authorization", "Bearer administrator")).andExpect(status().isForbidden());
        mvc.perform(post(route)).andExpect(status().isUnauthorized());
        mvc.perform(get(route).header("Authorization", "Bearer administrator")).andExpect(status().isNotFound());
    }

    @Test
    void onlyBookingIsOpenForPostOnPublicRoutes() throws Exception {
        mvc.perform(post("/api/v1/public/booking-periods")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/public/appointments/123")).andExpect(status().isUnauthorized());
    }

    /** Doctor records and profiles stay ADMIN only (WH-03); the active list stays shared. */
    @Test
    void doctorManagementIsAdminOnlyWhileTheActiveListStaysShared() throws Exception {
        String doctor = "/api/v1/admin/doctors/3f1c2a4e-8b7d-4c1a-9e2f-5d6b7a8c9d01";
        for (String token : List.of("receptionist", "administrator")) {
            int expected = token.equals("administrator") ? 404 : 403;
            String auth = "Bearer " + token;
            mvc.perform(post("/api/v1/admin/doctors").header("Authorization", auth)).andExpect(status().is(expected));
            mvc.perform(get("/api/v1/admin/doctors/manage").header("Authorization", auth)).andExpect(status().is(expected));
            mvc.perform(put(doctor).header("Authorization", auth)).andExpect(status().is(expected));
            mvc.perform(get("/api/v1/admin/doctors/3f1c2a4e-8b7d-4c1a-9e2f-5d6b7a8c9d01/profile").header("Authorization", auth))
                    .andExpect(status().is(expected));
            mvc.perform(put(doctor + "/profile").header("Authorization", auth)).andExpect(status().is(expected));
            mvc.perform(put(doctor + "/image").header("Authorization", auth)).andExpect(status().is(expected));
            mvc.perform(get("/api/v1/admin/doctors").header("Authorization", auth)).andExpect(status().isNotFound());
        }
        mvc.perform(post("/api/v1/admin/doctors")).andExpect(status().isUnauthorized());
    }

    /** Reception manages working hours; admin keeps access as a backup (WH-01, WH-02). */
    @Test
    void receptionAndAdminManageWorkingHours() throws Exception {
        String windows = "/api/v1/admin/doctors/3f1c2a4e-8b7d-4c1a-9e2f-5d6b7a8c9d01/booking-windows";
        String window = windows + "/3f1c2a4e-8b7d-4c1a-9e2f-5d6b7a8c9d02";
        for (String token : List.of("receptionist", "administrator")) {
            String auth = "Bearer " + token;
            mvc.perform(get(windows).header("Authorization", auth)).andExpect(status().isNotFound());
            mvc.perform(post(windows).header("Authorization", auth)).andExpect(status().isNotFound());
            mvc.perform(get(window).header("Authorization", auth)).andExpect(status().isNotFound());
            mvc.perform(put(window).header("Authorization", auth)).andExpect(status().isNotFound());
            mvc.perform(delete(window).header("Authorization", auth)).andExpect(status().isNotFound());
        }
        mvc.perform(get(windows)).andExpect(status().isUnauthorized());
        mvc.perform(post(windows)).andExpect(status().isUnauthorized());
    }

    /** The editor's reads (WH-05) are GET only; writes to the same paths stay ADMIN. */
    @Test
    void receptionReadsTheDoctorAndServicesButCannotChangeThem() throws Exception {
        String doctor = "/api/v1/admin/doctors/3f1c2a4e-8b7d-4c1a-9e2f-5d6b7a8c9d01";
        String reception = "Bearer receptionist";
        mvc.perform(get(doctor).header("Authorization", reception)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/admin/services").header("Authorization", reception)).andExpect(status().isNotFound());
        mvc.perform(put(doctor).header("Authorization", reception)).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/admin/services").header("Authorization", reception)).andExpect(status().isForbidden());
        mvc.perform(patch("/api/v1/admin/services/3f1c2a4e-8b7d-4c1a-9e2f-5d6b7a8c9d01/activate").header("Authorization", reception))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/doctors/manage").header("Authorization", reception)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/doctors/not-a-uuid/booking-windows").header("Authorization", reception))
                .andExpect(status().isForbidden());
        mvc.perform(get(doctor)).andExpect(status().isUnauthorized());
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
