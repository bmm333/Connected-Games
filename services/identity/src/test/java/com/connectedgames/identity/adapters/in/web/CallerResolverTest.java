package com.connectedgames.identity.adapters.in.web;

import com.connectedgames.identity.application.port.in.Caller;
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
    void aManagerManagesOnlyTheVenueOfItsRole() {
        Caller caller = CallerResolver.of(token(List.of(Map.of("role", "PLAYER"), Map.of(
                "role", "VENUE_MANAGER", "venueId", VENUE.toString(), "organizationId", ORGANIZATION.toString()))));

        assertThat(caller.managedVenues()).containsExactly(VENUE);
        assertThat(caller.platformAdmin()).isFalse();
        assertThat(caller.manages(VENUE)).isTrue();
        assertThat(caller.manages(UUID.randomUUID())).isFalse();
    }

    @Test
    void thePlatformAdminManagesEveryVenue() {
        Caller caller = CallerResolver.of(token(List.of(Map.of("role", "PLATFORM_ADMIN"))));

        assertThat(caller.managedVenues()).isEmpty();
        assertThat(caller.platformAdmin()).isTrue();
        assertThat(caller.manages(UUID.randomUUID())).isTrue();
    }

    @Test
    void aDisplayTokenWithNoRolesManagesNothing() {
        Caller caller = CallerResolver.of(token(List.of()));

        assertThat(caller.managedVenues()).isEmpty();
        assertThat(caller.manages(VENUE)).isFalse();
    }

    @Test
    void aTokenWithoutTheClaimManagesNothing() {
        Caller caller = CallerResolver.of(token(null));

        assertThat(caller.platformAdmin()).isFalse();
        assertThat(caller.manages(VENUE)).isFalse();
    }

    @Test
    void ignoresRolesThatAreNotObjectsAndManagersWithoutAVenue() {
        Caller caller = CallerResolver.of(token(List.of("PLATFORM_ADMIN", Map.of("role", "VENUE_MANAGER"))));

        assertThat(caller.managedVenues()).isEmpty();
        assertThat(caller.platformAdmin()).isFalse();
    }
}
