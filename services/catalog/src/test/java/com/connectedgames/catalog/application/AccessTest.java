package com.connectedgames.catalog.application;

import com.connectedgames.catalog.application.port.in.Caller;
import com.connectedgames.catalog.domain.venue.VenueId;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccessTest {

    private static final VenueId VENUE = new VenueId(UUID.randomUUID());
    private static final Caller NOBODY = new Caller(Set.of(), false, false);

    @Test
    void theManagerOfTheVenuePasses() {
        assertThatCode(() -> Access.requireManagerOf(new Caller(Set.of(VENUE), false, false), VENUE))
                .doesNotThrowAnyException();
    }

    @Test
    void theManagerOfAnotherVenueIsRefused() {
        Caller other = new Caller(Set.of(new VenueId(UUID.randomUUID())), false, false);

        assertThatThrownBy(() -> Access.requireManagerOf(other, VENUE)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void aPlatformAdminIsNotAManager() {
        assertThatThrownBy(() -> Access.requireManagerOf(new Caller(Set.of(), false, true), VENUE))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void onlyAGameAdminPassesTheGameAdminCheck() {
        assertThatCode(() -> Access.requireGameAdmin(new Caller(Set.of(), true, false))).doesNotThrowAnyException();
        assertThatThrownBy(() -> Access.requireGameAdmin(NOBODY)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void onlyAPlatformAdminPassesThePlatformAdminCheck() {
        assertThatCode(() -> Access.requirePlatformAdmin(new Caller(Set.of(), false, true))).doesNotThrowAnyException();
        assertThatThrownBy(() -> Access.requirePlatformAdmin(NOBODY)).isInstanceOf(ForbiddenException.class);
    }
}
