package com.connectedgames.match.application;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.match.application.port.in.Caller;
import com.connectedgames.match.application.port.out.TableActivityRepository;
import com.connectedgames.match.domain.MatchId;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.hub.HubState;
import com.connectedgames.match.domain.hub.HubStatus;
import com.connectedgames.match.domain.match.TableActivity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

class MonitoringServiceTest {

    private static final Instant T0 = Instant.parse("2026-12-30T20:00:00Z");
    private static final Instant NOW = T0.plusSeconds(60);
    private static final HubStatus STATUS = new HubStatus("1.4.0", List.of(), 0, true);
    private static final VenueId VENUE = new VenueId(UUID.fromString("00000000-0000-4000-8000-000000000002"));
    private static final VenueId OTHER = new VenueId(UUID.fromString("00000000-0000-4000-8000-000000000001"));
    private static final Caller MANAGER = new Caller("USER", UUID.randomUUID().toString(), Set.of(VENUE), false);
    private static final Caller ADMIN = new Caller("USER", UUID.randomUUID().toString(), Set.of(), true);
    private static final Caller PLAYER = new Caller("USER", UUID.randomUUID().toString());

    private final InMemoryHubStates hubs = new InMemoryHubStates();
    private final List<TableActivity> activity = new ArrayList<>();
    private final List<VenueId> activityAskedFor = new ArrayList<>();
    private final TableActivityRepository tables = venueId -> {
        activityAskedFor.add(venueId);
        return activity;
    };
    private final MonitoringService service =
            new MonitoringService(hubs, tables, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void theManagerOfTheVenueSeesItsHub() {
        hubs.recordPresence(VENUE, true, T0);

        assertThat(service.getHubState(MANAGER, VENUE)).isEqualTo(new HubState(VENUE, true, T0, null, null));
    }

    @Test
    void thePlatformAdminSeesTheHubOfAnyVenue() {
        hubs.recordPresence(OTHER, false, T0);

        assertThat(service.getHubState(ADMIN, OTHER).online()).isFalse();
    }

    @Test
    void theManagerOfAnotherVenueDoesNotSeeTheHub() {
        hubs.recordPresence(OTHER, true, T0);

        assertThatThrownBy(() -> service.getHubState(MANAGER, OTHER)).isInstanceOf(NotAManagerException.class);
    }

    @Test
    void aPlayerDoesNotSeeTheHub() {
        assertThatThrownBy(() -> service.getHubState(PLAYER, VENUE)).isInstanceOf(NotAManagerException.class);
    }

    @Test
    void aHubThatNeverConnectedHasNoState() {
        assertThatThrownBy(() -> service.getHubState(MANAGER, VENUE)).isInstanceOf(HubStateNotFoundException.class);
    }

    @Test
    void theRightsAreCheckedBeforeTheHubIsLookedFor() {
        assertThatThrownBy(() -> service.getHubState(PLAYER, new VenueId(UUID.randomUUID())))
                .isInstanceOf(NotAManagerException.class);
    }

    @Test
    void thePlatformAdminSeesEveryHubOfflineFirstThenByVenue() {
        VenueId third = new VenueId(UUID.fromString("f0000000-0000-4000-8000-000000000003"));
        hubs.recordPresence(third, true, T0);
        hubs.recordPresence(VENUE, true, T0);
        hubs.recordPresence(OTHER, true, T0);
        hubs.recordStatus(new VenueId(UUID.fromString("f0000000-0000-4000-8000-000000000004")),
                new HubStatus("1.0.0", List.of(), 0, true), T0);
        hubs.recordPresence(third, false, T0.plusSeconds(1));

        assertThat(service.listHubStates(ADMIN)).extracting(state -> state.venueId().value().toString())
                .containsExactly("f0000000-0000-4000-8000-000000000003", "f0000000-0000-4000-8000-000000000004",
                        "00000000-0000-4000-8000-000000000001", "00000000-0000-4000-8000-000000000002");
    }

    @Test
    void aHubWhoseLastStatusIsAtMostThreeMinutesOldIsOnline() {
        hubs.recordPresence(VENUE, true, T0);
        hubs.recordStatus(VENUE, STATUS, NOW.minus(HubState.MAX_SILENCE));

        assertThat(service.getHubState(MANAGER, VENUE).online()).isTrue();
    }

    @Test
    void aSilentHubIsOfflineForTheManager() {
        Instant lastStatus = NOW.minus(HubState.MAX_SILENCE).minusMillis(1);
        hubs.recordPresence(VENUE, true, T0.minusSeconds(3600));
        hubs.recordStatus(VENUE, STATUS, lastStatus);

        assertThat(service.getHubState(MANAGER, VENUE))
                .isEqualTo(new HubState(VENUE, false, lastStatus.plus(HubState.MAX_SILENCE), lastStatus, STATUS));
    }

    @Test
    void aSilentHubIsListedOfflineAmongTheOfflineHubs() {
        VenueId silent = new VenueId(UUID.fromString("f0000000-0000-4000-8000-000000000005"));
        hubs.recordPresence(VENUE, true, T0);
        hubs.recordStatus(VENUE, STATUS, NOW);
        hubs.recordPresence(silent, true, T0.minusSeconds(3600));
        hubs.recordStatus(silent, STATUS, NOW.minus(HubState.MAX_SILENCE).minusSeconds(1));
        hubs.recordPresence(OTHER, true, T0);

        assertThat(service.listHubStates(ADMIN)).extracting(HubState::venueId, HubState::online)
                .containsExactly(tuple(silent, false), tuple(OTHER, true), tuple(VENUE, true));
    }

    @Test
    void theListOfTheHubsIsForThePlatformAdminOnly() {
        assertThatThrownBy(() -> service.listHubStates(MANAGER)).isInstanceOf(NotAManagerException.class);
        assertThatThrownBy(() -> service.listHubStates(PLAYER)).isInstanceOf(NotAManagerException.class);
    }

    @Test
    void theTablesOfTheVenueComeMostRecentFirst() {
        TableActivity old = new TableActivity(new TableId(UUID.randomUUID()), T0, null);
        TableActivity recent = new TableActivity(new TableId(UUID.randomUUID()), T0.plusSeconds(60),
                new MatchId(UUID.randomUUID()));
        activity.add(old);
        activity.add(recent);

        assertThat(service.getTablesActivity(MANAGER, VENUE)).containsExactly(recent, old);
        assertThat(activityAskedFor).containsExactly(VENUE);
    }

    @Test
    void thePlatformAdminSeesTheTablesOfAnyVenue() {
        assertThat(service.getTablesActivity(ADMIN, OTHER)).isEmpty();
        assertThat(activityAskedFor).containsExactly(OTHER);
    }

    @Test
    void theTablesOfAnotherVenueAreNotShown() {
        assertThatThrownBy(() -> service.getTablesActivity(MANAGER, OTHER)).isInstanceOf(NotAManagerException.class);
        assertThatThrownBy(() -> service.getTablesActivity(PLAYER, VENUE)).isInstanceOf(NotAManagerException.class);
        assertThat(activityAskedFor).isEmpty();
    }
}
