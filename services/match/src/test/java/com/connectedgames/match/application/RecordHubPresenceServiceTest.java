package com.connectedgames.match.application;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.hub.HubState;
import com.connectedgames.match.domain.hub.HubStatus;

import static org.assertj.core.api.Assertions.assertThat;

class RecordHubPresenceServiceTest {

    private static final VenueId VENUE = new VenueId(UUID.randomUUID());
    private static final Instant T0 = Instant.parse("2026-12-30T20:00:00Z");

    private final InMemoryHubStates hubs = new InMemoryHubStates();

    private void at(Instant now, boolean online) {
        new RecordHubPresenceService(hubs, Clock.fixed(now, ZoneOffset.UTC)).record(VENUE, online);
    }

    private HubState state() {
        return hubs.findByVenue(VENUE).orElseThrow();
    }

    @Test
    void aHubThatSaysOnlineIsOnlineSinceTheCloudHeardIt() {
        at(T0, true);

        assertThat(state()).isEqualTo(new HubState(VENUE, true, T0, null, null));
    }

    @Test
    void aHubThatSaysOfflineIsOfflineSinceThen() {
        at(T0, true);

        at(T0.plusSeconds(60), false);

        assertThat(state().online()).isFalse();
        assertThat(state().since()).isEqualTo(T0.plusSeconds(60));
    }

    @Test
    void theSamePresenceAgainKeepsTheFirstTime() {
        at(T0, true);

        at(T0.plusSeconds(60), true);

        assertThat(state().since()).isEqualTo(T0);
    }

    @Test
    void thePresenceKeepsTheLastStatus() {
        HubStatus status = new HubStatus("1.4.0", List.of(new TableId(UUID.randomUUID())), 3, true);
        at(T0, true);
        hubs.recordStatus(VENUE, status, T0.plusSeconds(5));

        at(T0.plusSeconds(60), false);

        assertThat(state()).isEqualTo(new HubState(VENUE, false, T0.plusSeconds(60), T0.plusSeconds(5), status));
    }
}
