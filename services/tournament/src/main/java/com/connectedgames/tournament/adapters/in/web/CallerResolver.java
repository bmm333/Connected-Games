package com.connectedgames.tournament.adapters.in.web;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.security.oauth2.jwt.Jwt;

import com.connectedgames.tournament.application.port.in.Caller;
import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.PlayerId;
import com.connectedgames.tournament.domain.VenueId;

final class CallerResolver {

    private CallerResolver() {
    }

    static Caller of(Jwt token) {
        List<Map<?, ?>> roles = rolesOf(token);
        return new Caller(managedVenues(roles), has(roles, "PLATFORM_ADMIN"), playerOf(token));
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

    private static Map<VenueId, OrganizationId> managedVenues(List<Map<?, ?>> roles) {
        return roles.stream()
                .filter(role -> "VENUE_MANAGER".equals(role.get("role")))
                .filter(role -> role.get("venueId") != null && role.get("organizationId") != null)
                .collect(Collectors.toMap(role -> new VenueId(UUID.fromString(role.get("venueId").toString())),
                        role -> new OrganizationId(UUID.fromString(role.get("organizationId").toString())),
                        (first, second) -> first));
    }

    private static boolean has(List<Map<?, ?>> roles, String role) {
        return roles.stream().anyMatch(entry -> role.equals(entry.get("role")));
    }

    private static PlayerId playerOf(Jwt token) {
        String playerId = token.getClaimAsString("playerId");
        return playerId == null ? null : new PlayerId(UUID.fromString(playerId));
    }
}
