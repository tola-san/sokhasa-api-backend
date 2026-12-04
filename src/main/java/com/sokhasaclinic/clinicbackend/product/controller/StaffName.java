package com.sokhasaclinic.clinicbackend.product.controller;

import java.security.Principal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** The staff member's display name from the Keycloak token, for "changed by" fields (PR-21). */
final class StaffName {

    private StaffName() {
    }

    static String of(Principal principal) {
        if (principal instanceof JwtAuthenticationToken token) {
            Jwt jwt = token.getToken();
            String name = jwt.getClaimAsString("name");
            if (name == null || name.isBlank()) {
                name = jwt.getClaimAsString("preferred_username");
            }
            return name == null || name.isBlank() ? jwt.getSubject() : name;
        }
        return principal == null ? null : principal.getName();
    }
}
