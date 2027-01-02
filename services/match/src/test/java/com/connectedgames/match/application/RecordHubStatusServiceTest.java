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

class RecordHubStatusServiceTest {

    private static final VenueId VENUE = new VenueId(UUID.randomUUID());
    private static final Instant T0 = Instant.parse("2026-12-30T20:00:00Z");
    private static final HubStatus STATUS = new HubStatus("1.4.0", List.of(new TableId(UUID.randomUUID())), 3, true);

    private final InMemoryHubStates hubs = new InMemoryHubStates();

    private void statusAt(Instant now, HubStatus status) {
        new RecordHubStatusService(hubs, Clock.fixed(now, ZoneOffset.UTC)).record(VENUE, status);
    }

    private void presenceAt(Instant now, boolean online) {
        new RecordHubPresenceService(hubs, Clock.fixed(now, ZoneOffset.UTC)).record(VENUE, online);
    }

    private HubState state() {
        return hubs.findByVenue(VENUE).orElseThrow();
    }

    @Test
    void theStatusIsKeptWithTheTimeOfTheCloud() {
        presenceAt(T0, true);

        statusAt(T0.plusSeconds(1), STATUS);

        assertThat(state()).isEqualTo(new HubState(VENUE, true, T0, T0.plusSeconds(1), STATUS));
    }

    @Test
    void theNewStatusReplacesTheOldOne() {
        presenceAt(T0, true);
        statusAt(T0.plusSeconds(1), STATUS);
        HubStatus next = new HubStatus("1.4.0", List.of(), 0, false);

        statusAt(T0.plusSeconds(61), next);

        assertThat(state().status()).isEqualTo(next);
        assertThat(state().lastStatusAt()).isEqualTo(T0.plusSeconds(61));
    }

    @Test
    void aStatusDoesNotMakeAnOfflineHubOnline() {
        presenceAt(T0, false);

        statusAt(T0.plusSeconds(1), STATUS);

        assertThat(state()).isEqualTo(new HubState(VENUE, false, T0, T0.plusSeconds(1), STATUS));
    }

    @Test
    void aStatusBeforeAnyPresenceKeepsTheHubOfflineUntilThePresenceSaysOnline() {
        statusAt(T0, STATUS);

        assertThat(state()).isEqualTo(new HubState(VENUE, false, T0, T0, STATUS));

        presenceAt(T0.plusMillis(20), true);

        assertThat(state()).isEqualTo(new HubState(VENUE, true, T0.plusMillis(20), T0, STATUS));
    }
}
