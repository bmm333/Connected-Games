package com.connectedgames.match.adapters.out.persistence;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.match.domain.VenueId;

import static org.assertj.core.api.Assertions.assertThat;

class InMemoryHubPresenceTest {

    private static final VenueId VENUE = new VenueId(UUID.randomUUID());

    private final InMemoryHubPresence hubs = new InMemoryHubPresence();

    @Test
    void aHubNeverHeardIsOffline() {
        assertThat(hubs.isOnline(VENUE)).isFalse();
    }

    @Test
    void theLastWordOfTheHubCounts() {
        hubs.record(VENUE, true);
        assertThat(hubs.isOnline(VENUE)).isTrue();

        hubs.record(VENUE, false);
        assertThat(hubs.isOnline(VENUE)).isFalse();
    }

    @Test
    void eachVenueHasItsOwnHub() {
        hubs.record(VENUE, true);

        assertThat(hubs.isOnline(new VenueId(UUID.randomUUID()))).isFalse();
    }
}
