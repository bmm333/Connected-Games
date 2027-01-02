package com.connectedgames.match.adapters.out.persistence;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import com.connectedgames.match.Fixtures;
import com.connectedgames.match.TestcontainersConfiguration;
import com.connectedgames.match.domain.EventId;
import com.connectedgames.match.domain.GameMode;
import com.connectedgames.match.domain.MatchId;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.event.EndReason;
import com.connectedgames.match.domain.event.GoalScored;
import com.connectedgames.match.domain.event.MatchEnded;
import com.connectedgames.match.domain.event.MatchEvent;
import com.connectedgames.match.domain.event.MatchStarted;
import com.connectedgames.match.domain.event.SideScore;
import com.connectedgames.match.domain.event.SideSetup;
import com.connectedgames.match.domain.match.Match;
import com.connectedgames.match.domain.match.TableActivity;

import static com.connectedgames.match.domain.Side.BLUE;
import static com.connectedgames.match.domain.Side.RED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, MatchPersistenceAdapter.class, MatchEventPersistenceAdapter.class,
        TableActivityPersistenceAdapter.class})
class TableActivityPersistenceAdapterTest {

    private static final Instant HUB_CLOCK = Instant.parse("2020-01-01T00:00:00Z");
    private static final Instant T0 = Instant.parse("2026-12-30T20:00:00.654321Z");

    @Autowired MatchPersistenceAdapter matches;
    @Autowired MatchEventPersistenceAdapter events;
    @Autowired TableActivityPersistenceAdapter activity;
    @Autowired TestEntityManager em;

    private final VenueId venue = new VenueId(UUID.randomUUID());
    private final TableId tableA = new TableId(UUID.randomUUID());
    private final TableId tableB = new TableId(UUID.randomUUID());

    private static EventId newId() {
        return new EventId(UUID.randomUUID());
    }

    private MatchStarted started(TableId table, MatchId match, Instant at) {
        return new MatchStarted(newId(), venue, table, match, 1, at, Fixtures.TENANT, Fixtures.GAME_TYPE, null,
                GameMode.INDIVIDUAL, 5, List.of(new SideSetup(RED, null, "Red"), new SideSetup(BLUE, null, "Blue")));
    }

    private MatchEnded ended(TableId table, MatchId match) {
        return new MatchEnded(newId(), venue, table, match, 2, HUB_CLOCK, EndReason.SCORE_REACHED,
                List.of(new SideScore(RED, 5), new SideScore(BLUE, 3)), RED);
    }

    private void arrived(Instant at, MatchEvent... toSave) {
        for (MatchEvent event : toSave) {
            events.save(event, at);
        }
    }

    private void replay(MatchEvent... all) {
        matches.save(Match.replay(List.of(all)).orElseThrow());
        em.flush();
    }

    @Test
    void aVenueWithoutEventsHasNoActivity() {
        assertThat(activity.findByVenue(venue)).isEmpty();
    }

    @Test
    void eachTableHasTheTimeItsLastEventArrivedNotTheClockOfTheHub() {
        MatchId atA = new MatchId(UUID.randomUUID());
        MatchStarted start = started(tableA, atA, HUB_CLOCK);
        GoalScored goal = new GoalScored(newId(), venue, tableA, atA, 2, HUB_CLOCK, RED);
        arrived(T0, start);
        arrived(T0.plusSeconds(30), goal);
        replay(start, goal);

        assertThat(activity.findByVenue(venue)).containsExactly(new TableActivity(tableA, T0.plusSeconds(30), atA));
    }

    @Test
    void aTableWhoseMatchEndedHasNoCurrentMatch() {
        MatchId match = new MatchId(UUID.randomUUID());
        MatchStarted start = started(tableA, match, HUB_CLOCK);
        MatchEnded end = ended(tableA, match);
        arrived(T0, start, end);
        replay(start, end);

        assertThat(activity.findByVenue(venue)).containsExactly(new TableActivity(tableA, T0, null));
    }

    @Test
    void theCurrentMatchIsTheLatestStartedOfThoseInProgress() {
        MatchId older = new MatchId(UUID.randomUUID());
        MatchId newer = new MatchId(UUID.randomUUID());
        MatchStarted olderStart = started(tableA, older, HUB_CLOCK);
        MatchStarted newerStart = started(tableA, newer, HUB_CLOCK.plusSeconds(600));
        arrived(T0, olderStart, newerStart);
        replay(olderStart);
        replay(newerStart);

        assertThat(activity.findByVenue(venue)).containsExactly(new TableActivity(tableA, T0, newer));
    }

    @Test
    void theTablesComeMostRecentFirst() {
        MatchStarted atA = started(tableA, new MatchId(UUID.randomUUID()), HUB_CLOCK.plusSeconds(3600));
        MatchStarted atB = started(tableB, new MatchId(UUID.randomUUID()), HUB_CLOCK);
        arrived(T0, atA);
        arrived(T0.plusSeconds(5), atB);
        em.flush();

        assertThat(activity.findByVenue(venue)).extracting(TableActivity::tableId, TableActivity::lastEventAt)
                .containsExactly(tuple(tableB, T0.plusSeconds(5)),
                        tuple(tableA, T0));
    }

    @Test
    void theTablesOfAnotherVenueAreNotListed() {
        VenueId other = new VenueId(UUID.randomUUID());
        MatchId match = new MatchId(UUID.randomUUID());
        events.save(new MatchStarted(newId(), other, tableA, match, 1, HUB_CLOCK, Fixtures.TENANT, Fixtures.GAME_TYPE,
                null, GameMode.INDIVIDUAL, 5,
                List.of(new SideSetup(RED, null, "Red"), new SideSetup(BLUE, null, "Blue"))), T0);
        em.flush();

        assertThat(activity.findByVenue(venue)).isEmpty();
        assertThat(activity.findByVenue(other)).hasSize(1);
    }

    @Test
    void aMatchInProgressOfAnotherVenueOnTheSameTableIsNotTheCurrentOne() {
        VenueId other = new VenueId(UUID.randomUUID());
        MatchId mine = new MatchId(UUID.randomUUID());
        MatchStarted start = started(tableA, mine, HUB_CLOCK);
        MatchEnded end = ended(tableA, mine);
        arrived(T0, start, end);
        replay(start, end);
        MatchStarted elsewhere = new MatchStarted(newId(), other, tableA, new MatchId(UUID.randomUUID()), 1,
                HUB_CLOCK, Fixtures.TENANT, Fixtures.GAME_TYPE, null, GameMode.INDIVIDUAL, 5,
                List.of(new SideSetup(RED, null, "Red"), new SideSetup(BLUE, null, "Blue")));
        events.save(elsewhere, T0);
        replay(elsewhere);

        assertThat(activity.findByVenue(venue)).containsExactly(new TableActivity(tableA, T0, null));
    }
}
