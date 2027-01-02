package com.connectedgames.catalog.adapters.in.web;

import com.connectedgames.catalog.application.port.in.Caller;
import com.connectedgames.catalog.domain.venue.VenueId;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CallerResolverTest {

    private static final UUID VENUE = UUID.randomUUID();
    private static final UUID ORGANIZATION = UUID.randomUUID();

    private static Jwt token(Object roles) {
        Jwt.Builder builder = Jwt.withTokenValue("token").header("alg", "RS256").subject("someone")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60));
        if (roles != null) {
            builder.claim("roles", roles);
        }
        return builder.build();
    }

    @Test
    void aManagerManagesTheVenueOfItsRole() {
        Caller caller = CallerResolver.of(token(List.of(Map.of(
                "role", "VENUE_MANAGER", "venueId", VENUE.toString(), "organizationId", ORGANIZATION.toString()))));

        assertThat(caller.managedVenues()).containsExactly(new VenueId(VENUE));
        assertThat(caller.gameAdmin()).isFalse();
        assertThat(caller.platformAdmin()).isFalse();
    }

    @Test
    void readsTheAdministratorRoles() {
        Caller caller = CallerResolver.of(token(List.of(Map.of("role", "GAME_ADMIN"), Map.of("role", "PLATFORM_ADMIN"))));

        assertThat(caller.managedVenues()).isEmpty();
        assertThat(caller.gameAdmin()).isTrue();
        assertThat(caller.platformAdmin()).isTrue();
    }

    @Test
    void aTokenWithoutRolesCanDoNothing() {
        Caller caller = CallerResolver.of(token(null));

        assertThat(caller.managedVenues()).isEmpty();
        assertThat(caller.gameAdmin()).isFalse();
        assertThat(caller.platformAdmin()).isFalse();
    }

    @Test
    void ignoresRolesThatAreNotObjects() {
        Caller caller = CallerResolver.of(token(List.of("PLATFORM_ADMIN", Map.of("role", "VENUE_MANAGER"))));

        assertThat(caller.managedVenues()).isEmpty();
        assertThat(caller.platformAdmin()).isFalse();
    }
}
