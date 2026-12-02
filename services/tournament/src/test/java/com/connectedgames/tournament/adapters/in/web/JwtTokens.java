package com.connectedgames.tournament.adapters.in.web;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;

final class JwtTokens {

    private JwtTokens() {
    }

    static Map<String, String> role(String role, UUID organization) {
        return organization == null
                ? Map.of("role", role)
                : Map.of("role", role, "venueId", UUID.randomUUID().toString(), "organizationId",
                        organization.toString());
    }

    static JwtRequestPostProcessor user(UUID playerId, List<Map<String, String>> roles) {
        return user(UUID.randomUUID(), playerId, roles);
    }

    static JwtRequestPostProcessor user(UUID subject, UUID playerId, List<Map<String, String>> roles) {
        return SecurityMockMvcRequestPostProcessors.jwt().jwt(jwt -> {
            jwt.subject(subject.toString()).claim("kind", "USER").claim("roles", roles);
            if (playerId != null) {
                jwt.claim("playerId", playerId.toString());
            }
        });
    }

    static JwtRequestPostProcessor player(UUID playerId) {
        return user(playerId, List.of(role("PLAYER", null)));
    }

    static JwtRequestPostProcessor device(UUID organization) {
        return SecurityMockMvcRequestPostProcessors.jwt().jwt(jwt -> jwt.subject(UUID.randomUUID().toString())
                .claim("kind", "DEVICE")
                .claim("roles", List.of())
                .claim("organizationId", organization.toString())
                .claim("venueId", UUID.randomUUID().toString())
                .claim("tableId", UUID.randomUUID().toString()));
    }

    static JwtRequestPostProcessor withoutClaims() {
        return SecurityMockMvcRequestPostProcessors.jwt().jwt(jwt -> jwt.subject(UUID.randomUUID().toString()));
    }
}
