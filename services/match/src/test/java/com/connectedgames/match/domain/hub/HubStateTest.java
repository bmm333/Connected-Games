package com.connectedgames.match.domain.hub;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.match.domain.VenueId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HubStateTest {

    private static final Instant T0 = Instant.parse("2026-12-30T20:00:00Z");
    private static final VenueId VENUE = new VenueId(UUID.randomUUID());
    private static final HubStatus STATUS = new HubStatus("1.4.0", List.of(), 0, true);

    private static HubState state(String venueId, boolean online) {
        return new HubState(new VenueId(UUID.fromString(venueId)), online, T0, null, null);
    }

    @Test
    void aHubHeardOnlyByItsPresenceHasNoStatus() {
        HubState state = new HubState(VENUE, true, T0, null, null);

        assertThat(state.status()).isNull();
        assertThat(state.lastStatusAt()).isNull();
    }

    @Test
    void aStatusComesWithTheTimeItArrived() {
        assertThat(new HubState(VENUE, true, T0, T0.plusSeconds(1), STATUS).lastStatusAt())
                .isEqualTo(T0.plusSeconds(1));
        assertThatThrownBy(() -> new HubState(VENUE, true, T0, null, STATUS))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new HubState(VENUE, true, T0, T0, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aStateHasAVenueAndATime() {
        assertThatThrownBy(() -> new HubState(null, true, T0, null, null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new HubState(VENUE, true, null, null, null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void aHubIsOnlineWhileItsLastStatusIsAtMostThreeMinutesOld() {
        HubState state = new HubState(VENUE, true, T0, T0.plusSeconds(10), STATUS);

        assertThat(state.isOnlineAt(T0.plusSeconds(10))).isTrue();
        assertThat(state.isOnlineAt(T0.plusSeconds(10).plus(HubState.MAX_SILENCE))).isTrue();
        assertThat(state.isOnlineAt(T0.plusSeconds(10).plus(HubState.MAX_SILENCE).plusMillis(1))).isFalse();
    }

    @Test
    void aHubWithoutStatusIsTrustedOnItsPresence() {
        HubState state = new HubState(VENUE, true, T0, null, null);

        assertThat(state.isOnlineAt(T0.plus(Duration.ofDays(30)))).isTrue();
        assertThat(state.seenAt(T0.plus(Duration.ofDays(30)))).isSameAs(state);
    }

    @Test
    void anOfflineHubStaysOfflineWhateverItsStatus() {
        HubState state = new HubState(VENUE, false, T0, T0.plusSeconds(1), STATUS);

        assertThat(state.isOnlineAt(T0.plusSeconds(1))).isFalse();
        assertThat(state.seenAt(T0.plusSeconds(1))).isSameAs(state);
    }

    @Test
    void aHubThatSpeaksIsSeenAsItIs() {
        HubState state = new HubState(VENUE, true, T0, T0.plusSeconds(10), STATUS);

        assertThat(state.seenAt(T0.plusSeconds(70))).isSameAs(state);
    }

    @Test
    void aSilentHubIsSeenOfflineSinceItsSilenceWentOverTheLimit() {
        Instant lastStatus = T0.plusSeconds(10);
        HubState state = new HubState(VENUE, true, T0, lastStatus, STATUS);

        assertThat(state.seenAt(T0.plus(Duration.ofHours(1))))
                .isEqualTo(new HubState(VENUE, false, lastStatus.plus(HubState.MAX_SILENCE), lastStatus, STATUS));
    }

    @Test
    void aHubBackOnlineWithAnOldStatusIsSeenOfflineSinceItCameBack() {
        Instant back = T0.plus(Duration.ofMinutes(10));
        HubState state = new HubState(VENUE, true, back, T0, STATUS);

        assertThat(state.seenAt(back.plusSeconds(1))).isEqualTo(new HubState(VENUE, false, back, T0, STATUS));
    }

    @Test
    void offlineHubsComeFirstThenByVenueAsTheDatabaseOrdersThem() {
        HubState onlineLow = state("00000000-0000-4000-8000-000000000001", true);
        HubState onlineHigh = state("f0000000-0000-4000-8000-000000000001", true);
        HubState offlineHigh = state("f0000000-0000-4000-8000-000000000002", false);
        HubState offlineLow = state("00000000-0000-4000-8000-000000000002", false);

        assertThat(List.of(onlineHigh, offlineHigh, onlineLow, offlineLow).stream().sorted(HubState.OFFLINE_FIRST))
                .containsExactly(offlineLow, offlineHigh, onlineLow, onlineHigh);
    }
}
