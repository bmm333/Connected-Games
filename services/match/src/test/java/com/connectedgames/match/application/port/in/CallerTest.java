package com.connectedgames.match.application.port.in;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.connectedgames.match.domain.PlayerId;
import com.connectedgames.match.domain.VenueId;

import static org.assertj.core.api.Assertions.assertThat;

class CallerTest {

    @ParameterizedTest
    @ValueSource(strings = {"GUEST", "USER"})
    void aGuestOrAUserWithAPlayerIdIsThatPlayer(String kind) {
        assertThat(new Caller(kind, "player-1").player()).contains(new PlayerId("player-1"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"DEVICE", "guest", "ADMIN", ""})
    void anyOtherKindIsNoPlayer(String kind) {
        assertThat(new Caller(kind, "player-1").player()).isEmpty();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void withoutPlayerIdThereIsNoPlayer(String playerId) {
        assertThat(new Caller("USER", playerId).player()).isEmpty();
    }

    @Test
    void aPlayerIdTooLongIsNoPlayer() {
        assertThat(new Caller("USER", "p".repeat(65)).player()).isEmpty();
    }

    @Test
    void aManagerManagesItsVenuesOnly() {
        VenueId venue = new VenueId(UUID.randomUUID());
        Caller manager = new Caller("USER", "player-1", Set.of(venue), false);

        assertThat(manager.manages(venue)).isTrue();
        assertThat(manager.manages(new VenueId(UUID.randomUUID()))).isFalse();
    }

    @Test
    void thePlatformAdminManagesEveryVenue() {
        assertThat(new Caller("USER", "player-1", Set.of(), true).manages(new VenueId(UUID.randomUUID()))).isTrue();
    }

    @Test
    void aPlayerManagesNoVenue() {
        Caller player = new Caller("USER", "player-1");

        assertThat(player.manages(new VenueId(UUID.randomUUID()))).isFalse();
        assertThat(player.platformAdmin()).isFalse();
        assertThat(player.managedVenues()).isEmpty();
    }
}
