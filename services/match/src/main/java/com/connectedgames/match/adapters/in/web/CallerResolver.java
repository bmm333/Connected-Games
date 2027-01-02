package com.connectedgames.match.adapters.in.web;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.security.oauth2.jwt.Jwt;

import com.connectedgames.match.application.port.in.Caller;
import com.connectedgames.match.domain.VenueId;

final class CallerResolver {

    private CallerResolver() {
    }

    static Caller of(Jwt token) {
        List<Map<?, ?>> roles = rolesOf(token);
        return new Caller(token.getClaimAsString("kind"), token.getClaimAsString("playerId"), managedVenues(roles),
                has(roles, "PLATFORM_ADMIN"));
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
                .map(role -> venueOf(role.get("venueId")))
                .flatMap(Optional::stream)
                .collect(Collectors.toSet());
    }

    private static Optional<VenueId> venueOf(Object venueId) {
        if (venueId == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(new VenueId(UUID.fromString(venueId.toString())));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static boolean has(List<Map<?, ?>> roles, String name) {
        return roles.stream().anyMatch(role -> name.equals(role.get("role")));
    }
}
