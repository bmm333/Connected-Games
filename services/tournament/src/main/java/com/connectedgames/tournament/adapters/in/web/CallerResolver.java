package com.connectedgames.tournament.adapters.in.web;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.security.oauth2.jwt.Jwt;

import com.connectedgames.tournament.application.port.in.Caller;
import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.PlayerId;

final class CallerResolver {

    private CallerResolver() {
    }

    static Caller of(Jwt token) {
        return new Caller(managedBy(token), playerOf(token));
    }

    private static Set<OrganizationId> managedBy(Jwt token) {
        Object claim = token.getClaim("roles");
        if (!(claim instanceof List<?> roles)) {
            return Set.of();
        }
        return roles.stream()
                .filter(Map.class::isInstance)
                .<Map<?, ?>>map(Map.class::cast)
                .filter(role -> "VENUE_MANAGER".equals(role.get("role")))
                .filter(role -> role.get("organizationId") != null)
                .map(role -> new OrganizationId(UUID.fromString(role.get("organizationId").toString())))
                .collect(Collectors.toSet());
    }

    private static PlayerId playerOf(Jwt token) {
        String playerId = token.getClaimAsString("playerId");
        return playerId == null ? null : new PlayerId(UUID.fromString(playerId));
    }
}
