package com.connectedgames.match.infrastructure;

import com.connectedgames.match.Fixtures;
import com.connectedgames.match.MosquittoTestConfiguration;
import com.connectedgames.match.TestcontainersConfiguration;
import com.connectedgames.match.application.RecordMatchEventService;
import com.connectedgames.match.application.port.in.EventTopic;
import com.connectedgames.match.application.port.in.RecordMatchEventUseCase;
import com.connectedgames.match.application.port.in.RecordResult;
import com.connectedgames.match.application.port.out.MatchCompletedOutbox;
import com.connectedgames.match.application.port.out.MatchEventRepository;
import com.connectedgames.match.application.port.out.MatchRepository;
import com.connectedgames.match.domain.EventId;
import com.connectedgames.match.domain.GameMode;
import com.connectedgames.match.domain.MatchId;
import com.connectedgames.match.domain.Side;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.event.EndReason;
import com.connectedgames.match.domain.event.MatchEnded;
import com.connectedgames.match.domain.event.MatchEvent;
import com.connectedgames.match.domain.event.MatchStarted;
import com.connectedgames.match.domain.event.SideScore;
import com.connectedgames.match.domain.event.SideSetup;
import com.connectedgames.match.domain.match.MatchStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;

@Import({TestcontainersConfiguration.class, MosquittoTestConfiguration.class})
@SpringBootTest
class MatchCopiesRaceTest {

    private static final Instant NOW = Instant.parse("2026-11-16T20:00:00Z");

    @Autowired MatchEventRepository events;
    @Autowired MatchRepository matches;
    @Autowired MatchCompletedOutbox outbox;
    @Autowired PlatformTransactionManager transactions;
    @Autowired JdbcTemplate jdbc;

    private final VenueId venue = new VenueId(UUID.randomUUID());
    private final TableId table = new TableId(UUID.randomUUID());
    private final MatchId match = new MatchId(UUID.randomUUID());
    private final EventTopic topic = new EventTopic(venue, table, match);

    private RecordMatchEventUseCase copy(MatchEventRepository events) {
        return new TransactionalRecordMatchEvent(
                new RecordMatchEventService(events, matches, outbox, UUID::randomUUID, Clock.systemUTC()), transactions,
                (t, m) -> { });
    }

    @Test
    void theStartAndTheEndOfANewMatchOnTwoCopiesCloseTheMatch() throws Exception {
        CountDownLatch aHasRead = new CountDownLatch(1);
        CountDownLatch aMayGoOn = new CountDownLatch(1);
        MatchEventRepository slowEvents = new MatchEventRepository() {
            public void save(MatchEvent e, Instant at) { events.save(e, at); }
            public boolean existsById(EventId id) { return events.existsById(id); }
            public boolean existsByMatchAndSeq(VenueId v, MatchId m, int seq) { return events.existsByMatchAndSeq(v, m, seq); }
            public List<MatchEvent> findByMatchId(VenueId v, MatchId m) {
                List<MatchEvent> read = events.findByMatchId(v, m);
                aHasRead.countDown();
                try { aMayGoOn.await(10, TimeUnit.SECONDS); } catch (InterruptedException e) { throw new IllegalStateException(e); }
                return read;
            }
        };
        RecordMatchEventUseCase a = copy(slowEvents);
        RecordMatchEventUseCase b = copy(events);

        CompletableFuture<RecordResult> byA = CompletableFuture.supplyAsync(() -> a.record(started(), topic));
        assertThat(aHasRead.await(5, TimeUnit.SECONDS)).isTrue();
        CompletableFuture<RecordResult> byB = CompletableFuture.supplyAsync(() -> b.record(ended(), topic));
        try {
            byB.get(1, TimeUnit.SECONDS);
        } catch (TimeoutException bWaitsForA) {
        }
        aMayGoOn.countDown();

        assertThat(byA.get(10, TimeUnit.SECONDS)).isInstanceOf(RecordResult.Accepted.class);
        assertThat(byB.get(10, TimeUnit.SECONDS)).isInstanceOf(RecordResult.Accepted.class);
        assertThat(matches.findById(match).orElseThrow().status()).isEqualTo(MatchStatus.COMPLETED);
        assertThat(jdbc.queryForObject("select count(*) from match.outbox_event where match_id = ?", Integer.class,
                match.value())).isEqualTo(1);
    }

    private MatchStarted started() {
        return new MatchStarted(new EventId(UUID.randomUUID()), venue, table, match, 1, NOW, Fixtures.TENANT,
                Fixtures.GAME_TYPE, null, GameMode.INDIVIDUAL, 5,
                List.of(new SideSetup(Side.RED, null, null), new SideSetup(Side.BLUE, null, null)));
    }

    private MatchEnded ended() {
        return new MatchEnded(new EventId(UUID.randomUUID()), venue, table, match, 2, NOW.plusSeconds(600),
                EndReason.SCORE_REACHED, List.of(new SideScore(Side.RED, 5), new SideScore(Side.BLUE, 3)), Side.RED);
    }
}
