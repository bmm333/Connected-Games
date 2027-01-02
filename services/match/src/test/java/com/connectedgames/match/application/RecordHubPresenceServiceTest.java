package com.connectedgames.match.application;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.match.domain.VenueId;

import static org.assertj.core.api.Assertions.assertThat;

class RecordHubPresenceServiceTest {

    private static final VenueId VENUE = new VenueId(UUID.randomUUID());

    private final FakeHubPresence hubs = new FakeHubPresence();
    private final RecordHubPresenceService service = new RecordHubPresenceService(hubs);

    @Test
    void aHubThatSaysOnlineIsOnline() {
        service.record(VENUE, true);

        assertThat(hubs.isOnline(VENUE)).isTrue();
    }

    @Test
    void aHubThatSaysOfflineIsOffline() {
        service.record(VENUE, true);

        service.record(VENUE, false);

        assertThat(hubs.isOnline(VENUE)).isFalse();
    }
}
