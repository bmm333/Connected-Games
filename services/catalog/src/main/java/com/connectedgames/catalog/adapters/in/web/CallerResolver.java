package com.connectedgames.catalog.adapters.in.web;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.security.oauth2.jwt.Jwt;

import com.connectedgames.catalog.application.port.in.Caller;
import com.connectedgames.catalog.domain.venue.VenueId;

final class CallerResolver {

    private CallerResolver() {
    }

    static Caller of(Jwt token) {
        List<Map<?, ?>> roles = rolesOf(token);
        return new Caller(managedVenues(roles), has(roles, "GAME_ADMIN"), has(roles, "PLATFORM_ADMIN"));
    }

    private static List<Map<?, ?>> rolesOf(Jwt token) {
        Object claim = token.getClaim("roles");
        if (!(claim instanceof List<?> roles)) {
            return List.of();
        }
        return roles.stream()
                .filter(Map.class::isInstance)
                .<Map<?, ?>>map(Map.class::cast)
                .toList();
    }

    private static Set<VenueId> managedVenues(List<Map<?, ?>> roles) {
        return roles.stream()
                .filter(role -> "VENUE_MANAGER".equals(role.get("role")))
                .filter(role -> role.get("venueId") != null)
                .map(role -> new VenueId(UUID.fromString(role.get("venueId").toString())))
                .collect(Collectors.toSet());
    }

    private static boolean has(List<Map<?, ?>> roles, String name) {
        return roles.stream().anyMatch(role -> name.equals(role.get("role")));
    }
}
