package com.connectedgames.match.adapters.out.persistence;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.connectedgames.match.TestcontainersConfiguration;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.hub.HubState;
import com.connectedgames.match.domain.hub.HubStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, HubStatePersistenceAdapter.class})
class HubStatePersistenceAdapterTest {

    private static final Instant T0 = Instant.parse("2026-12-30T20:00:00.123456Z");
    private static final TableId TABLE_A = new TableId(UUID.randomUUID());
    private static final TableId TABLE_B = new TableId(UUID.randomUUID());
    private static final HubStatus STATUS = new HubStatus("1.4.0", List.of(TABLE_B, TABLE_A), 12, false);

    @Autowired HubStatePersistenceAdapter hubs;
    @Autowired JdbcTemplate jdbc;

    private final VenueId venue = new VenueId(UUID.randomUUID());

    private HubState state() {
        return hubs.findByVenue(venue).orElseThrow();
    }

    @Test
    void aVenueNeverHeardHasNoState() {
        assertThat(hubs.findByVenue(venue)).isEmpty();
    }

    @Test
    void theFirstPresenceCreatesTheState() {
        hubs.recordPresence(venue, true, T0);

        assertThat(state()).isEqualTo(new HubState(venue, true, T0, null, null));
    }

    @Test
    void theSamePresenceAgainKeepsTheFirstTime() {
        hubs.recordPresence(venue, true, T0);

        hubs.recordPresence(venue, true, T0.plusSeconds(60));

        assertThat(state().since()).isEqualTo(T0);
    }

    @Test
    void aChangeOfPresenceMovesTheTime() {
        hubs.recordPresence(venue, true, T0);

        hubs.recordPresence(venue, false, T0.plusSeconds(60));

        assertThat(state()).isEqualTo(new HubState(venue, false, T0.plusSeconds(60), null, null));
    }

    @Test
    void aStatusIsKeptWithEveryFieldAndTheOrderOfTheTables() {
        hubs.recordPresence(venue, true, T0);

        hubs.recordStatus(venue, STATUS, T0.plusSeconds(1));

        assertThat(state()).isEqualTo(new HubState(venue, true, T0, T0.plusSeconds(1), STATUS));
    }

    @Test
    void thePresenceIsReadAsStoredHoweverOldTheLastStatus() {
        hubs.recordPresence(venue, true, T0.minus(Duration.ofDays(1)));
        hubs.recordStatus(venue, STATUS, T0.minus(Duration.ofDays(1)));

        assertThat(state().online()).isTrue();
        assertThat(hubs.findAll()).filteredOn(state -> state.venueId().equals(venue))
                .extracting(HubState::online).containsExactly(true);
    }

    @Test
    void aStatusWithoutTablesIsKept() {
        HubStatus empty = new HubStatus("dev", List.of(), 0, true);

        hubs.recordStatus(venue, empty, T0);

        assertThat(state().status()).isEqualTo(empty);
    }

    @Test
    void aStatusDoesNotChangeThePresence() {
        hubs.recordPresence(venue, false, T0);

        hubs.recordStatus(venue, STATUS, T0.plusSeconds(1));

        assertThat(state()).isEqualTo(new HubState(venue, false, T0, T0.plusSeconds(1), STATUS));
    }

    @Test
    void aStatusBeforeAnyPresenceCreatesAnOfflineStateThatThePresenceTurnsOnline() {
        hubs.recordStatus(venue, STATUS, T0);

        assertThat(state()).isEqualTo(new HubState(venue, false, T0, T0, STATUS));

        hubs.recordPresence(venue, true, T0.plusMillis(20));

        assertThat(state()).isEqualTo(new HubState(venue, true, T0.plusMillis(20), T0, STATUS));
    }

    @Test
    void aNewerStatusReplacesTheOldOneAndAnOlderOneDoesNot() {
        HubStatus newer = new HubStatus("1.5.0", List.of(TABLE_A), 0, true);
        hubs.recordStatus(venue, STATUS, T0);

        hubs.recordStatus(venue, newer, T0.plusSeconds(60));
        hubs.recordStatus(venue, STATUS, T0.plusSeconds(59));

        assertThat(state().status()).isEqualTo(newer);
        assertThat(state().lastStatusAt()).isEqualTo(T0.plusSeconds(60));
    }

    @Test
    void thePresenceKeepsTheLastStatus() {
        hubs.recordPresence(venue, true, T0);
        hubs.recordStatus(venue, STATUS, T0.plusSeconds(1));

        hubs.recordPresence(venue, false, T0.plusSeconds(90));

        assertThat(state()).isEqualTo(new HubState(venue, false, T0.plusSeconds(90), T0.plusSeconds(1), STATUS));
    }

    @Test
    void listsEveryHubOfflineFirstThenByVenue() {
        jdbc.update("delete from match.hub_state");
        VenueId onlineLow = new VenueId(UUID.fromString("00000000-0000-4000-8000-000000000001"));
        VenueId onlineHigh = new VenueId(UUID.fromString("f0000000-0000-4000-8000-000000000001"));
        VenueId offlineHigh = new VenueId(UUID.fromString("f0000000-0000-4000-8000-000000000002"));
        VenueId offlineLow = new VenueId(UUID.fromString("00000000-0000-4000-8000-000000000002"));
        hubs.recordPresence(onlineHigh, true, T0);
        hubs.recordPresence(offlineHigh, false, T0);
        hubs.recordPresence(onlineLow, true, T0);
        hubs.recordStatus(offlineLow, STATUS, T0);

        assertThat(hubs.findAll()).extracting(HubState::venueId)
                .containsExactly(offlineLow, offlineHigh, onlineLow, onlineHigh);
    }

    @Test
    void theDatabaseRefusesAStatusWithoutItsTime() {
        assertThatThrownBy(() -> jdbc.update("""
                insert into match.hub_state (venue_id, online, since, version, tables, pending_events, local_broker)
                values (?, true, now(), '1.4.0', '{}', 0, true)""", UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void theDatabaseRefusesANegativeBacklog() {
        assertThatThrownBy(() -> jdbc.update("""
                insert into match.hub_state (venue_id, online, since, last_status_at, version, tables, pending_events,
                                             local_broker)
                values (?, true, now(), now(), '1.4.0', '{}', -1, true)""", UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void copiesThatHearTheSamePresenceAtOnceKeepOneTime() throws Exception {
        VenueId shared = new VenueId(UUID.randomUUID());
        try {
            List<Instant> heard = everyCopyHears(shared, true, T0);
            Instant since = hubs.findByVenue(shared).orElseThrow().since();
            assertThat(heard).contains(since);

            everyCopyHears(shared, true, T0.plusSeconds(60));
            assertThat(hubs.findByVenue(shared).orElseThrow().since()).isEqualTo(since);

            List<Instant> offline = everyCopyHears(shared, false, T0.plusSeconds(120));
            HubState state = hubs.findByVenue(shared).orElseThrow();
            assertThat(state.online()).isFalse();
            assertThat(offline).contains(state.since());
        } finally {
            jdbc.update("delete from match.hub_state where venue_id = ?", shared.value());
        }
    }

    private List<Instant> everyCopyHears(VenueId shared, boolean online, Instant from) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        List<Instant> times = IntStream.range(0, 8).mapToObj(i -> from.plusMillis(i)).toList();
        List<CompletableFuture<Void>> copies = times.stream().map(at -> CompletableFuture.runAsync(() -> {
            try {
                start.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            hubs.recordPresence(shared, online, at);
        })).toList();
        start.countDown();
        CompletableFuture.allOf(copies.toArray(CompletableFuture[]::new)).get(10, TimeUnit.SECONDS);
        assertThat(jdbc.queryForObject("select count(*) from match.hub_state where venue_id = ?", Integer.class,
                shared.value())).isEqualTo(1);
        return times;
    }
}
