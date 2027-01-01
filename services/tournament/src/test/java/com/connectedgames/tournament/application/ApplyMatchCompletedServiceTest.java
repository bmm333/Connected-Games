package com.connectedgames.tournament.application;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import com.connectedgames.tournament.application.port.in.CompletedMatch;
import com.connectedgames.tournament.application.port.in.ManualResult;
import com.connectedgames.tournament.application.port.in.MatchCompletedResult;
import com.connectedgames.tournament.application.port.in.Page;
import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.MatchId;
import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.ParticipantId;
import com.connectedgames.tournament.domain.ResultSource;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.match.MatchTable;
import com.connectedgames.tournament.domain.match.RejectedResult;
import com.connectedgames.tournament.domain.match.RejectionReason;
import com.connectedgames.tournament.domain.match.TournamentMatch;
import com.connectedgames.tournament.domain.match.TournamentMatchStatus;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentStatus;

import static com.connectedgames.tournament.application.AppFixtures.CHESS;
import static com.connectedgames.tournament.application.AppFixtures.FOOSBALL;
import static com.connectedgames.tournament.application.AppFixtures.FOOSBALL_TABLE;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_A;
import static com.connectedgames.tournament.application.AppFixtures.NOW;
import static com.connectedgames.tournament.application.AppFixtures.ORG_A;
import static com.connectedgames.tournament.application.AppFixtures.ORG_B;
import static com.connectedgames.tournament.application.AppFixtures.TABLE;
import static com.connectedgames.tournament.application.AppFixtures.TABLE_A2;
import static com.connectedgames.tournament.application.AppFixtures.TABLE_B;
import static com.connectedgames.tournament.application.AppFixtures.VENUE;
import static com.connectedgames.tournament.application.AppFixtures.VENUE_A2;
import static com.connectedgames.tournament.application.AppFixtures.VENUE_B;
import static org.assertj.core.api.Assertions.assertThat;

class ApplyMatchCompletedServiceTest {

    private static final Duration ENDED = Duration.ofSeconds(600);
    private static final Page ALL = new Page(100, 0);
    private static final MatchTable AT_TABLE = new MatchTable(VENUE, TABLE);
    private static final MatchTable AT_A2 = new MatchTable(VENUE_A2, TABLE_A2);

    private final Harness world = new Harness();

    private static String discardedBecause(MatchCompletedResult result) {
        assertThat(result).isInstanceOf(MatchCompletedResult.Discarded.class);
        return ((MatchCompletedResult.Discarded) result).reason();
    }

    private static RejectionReason rejectedBecause(MatchCompletedResult result) {
        assertThat(result).isInstanceOf(MatchCompletedResult.Rejected.class);
        return ((MatchCompletedResult.Rejected) result).reason();
    }

    private static CompletedMatch event(OrganizationId tenant, MatchTable at, GameTypeId game, TournamentMatch match,
                                        ParticipantId red, ParticipantId blue, long number) {
        return new CompletedMatch(tenant, at == null ? null : at.venueId(), at == null ? null : at.tableId(), game,
                new MatchId(new UUID(30, number)), match.id(), false, Side.RED, red, blue, 5, 2, NOW.plus(ENDED));
    }

    private static CompletedMatch from(MatchTable at, TournamentMatch match, long number) {
        return event(ORG_A, at, CHESS, match, match.red().id(), match.blue().id(), number);
    }

    private static CompletedMatch eventOf(TournamentMatch match, ParticipantId red, ParticipantId blue, long number) {
        return event(ORG_A, AT_TABLE, CHESS, match, red, blue, number);
    }

    private RejectedResult storedAs(CompletedMatch event, RejectionReason reason) {
        return new RejectedResult(event.matchId(), event.tournamentMatchId(), reason, event.venueId(),
                event.tableId(), event.gameTypeId(), event.winnerSide(), event.red(), event.blue(), event.redScore(),
                event.blueScore(), event.endedAt(), world.clock.instant());
    }

    private List<RejectedResult> rejectedOf(Tournament tournament) {
        return world.rejected.of(tournament.id(), ALL);
    }

    private TournamentMatch stored(Tournament tournament, TournamentMatch match) {
        return world.reload(tournament.id()).bracket().find(match.id()).orElseThrow();
    }

    @Test
    void appliesTheResultOfAMatch() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.onTable(world.readyMatch(started));

        MatchCompletedResult result = world.completed.apply(world.completedMatch(ready, Side.RED, 5, 2, 1));

        assertThat(result).isEqualTo(new MatchCompletedResult.Applied(started.id()));
        TournamentMatch stored = stored(started, ready);
        assertThat(stored.status()).isEqualTo(TournamentMatchStatus.COMPLETED);
        assertThat(stored.outcome().source()).isEqualTo(ResultSource.MATCH);
        assertThat(stored.outcome().matchId()).isEqualTo(new MatchId(new UUID(30, 1)));
        assertThat(stored.outcome().winnerSide()).isEqualTo(Side.RED);
        assertThat(stored.outcome().redScore()).isEqualTo(5);
        assertThat(stored.outcome().blueScore()).isEqualTo(2);
        assertThat(stored.outcome().completedAt()).isEqualTo(NOW.plus(ENDED));
        assertThat(rejectedOf(started)).isEmpty();
    }

    @Test
    void theResultKeepsTheTableWhereItWasPlayed() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.onTable(world.readyMatch(started));

        world.completed.apply(world.completedMatch(ready, Side.RED, 5, 2, 1));

        TournamentMatch stored = stored(started, ready);
        assertThat(stored.table()).isEqualTo(AT_TABLE);
        assertThat(stored.outcome().playedAt()).isEqualTo(AT_TABLE);
    }

    @Test
    void theTableOfAnotherVenueOfTheTournamentCountsWhenItIsTheOneChosen() {
        Tournament started = world.startedOver(Set.of(VENUE, VENUE_A2), 4);
        TournamentMatch ready = world.onTable(world.readyMatch(started), AT_A2);

        MatchCompletedResult result = world.completed.apply(from(AT_A2, ready, 1));

        assertThat(result).isEqualTo(new MatchCompletedResult.Applied(started.id()));
        assertThat(stored(started, ready).outcome().playedAt()).isEqualTo(AT_A2);
    }

    @Test
    void afterAMoveOnlyTheNewTableCounts() {
        Tournament started = world.startedOver(Set.of(VENUE, VENUE_A2), 4);
        TournamentMatch ready = world.onTable(world.readyMatch(started), AT_TABLE);
        world.onTable(ready, AT_A2);

        MatchCompletedResult fromTheOldTable = world.completed.apply(from(AT_TABLE, ready, 1));
        MatchCompletedResult fromTheNewTable = world.completed.apply(from(AT_A2, ready, 2));

        assertThat(rejectedBecause(fromTheOldTable)).isEqualTo(RejectionReason.OTHER_TABLE);
        assertThat(fromTheNewTable).isEqualTo(new MatchCompletedResult.Applied(started.id()));
        assertThat(stored(started, ready).outcome().matchId()).isEqualTo(new MatchId(new UUID(30, 2)));
    }

    @Test
    void theWinnerGoesOnInTheBracket() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.onTable(world.readyMatch(started));

        world.completed.apply(world.completedMatch(ready, Side.BLUE, 1, 5, 1));

        TournamentMatch finalMatch = world.matchAt(world.reload(started.id()), 2, 0);
        assertThat(Stream.of(finalMatch.red(), finalMatch.blue())).contains(ready.blue());
    }

    @Test
    void theLastMatchCompletesTheTournamentAtTheTimeOfTheCall() {
        Tournament started = world.started(2);
        TournamentMatch ready = world.onTable(world.readyMatch(started));
        world.clock.advance(Duration.ofHours(1));

        world.completed.apply(world.completedMatch(ready, Side.RED, 5, 2, 1));

        Tournament completed = world.reload(started.id());
        assertThat(completed.status()).isEqualTo(TournamentStatus.COMPLETED);
        assertThat(completed.completedAt()).isEqualTo(NOW.plusSeconds(3600));
    }

    @Test
    void aRepeatedMessageChangesNothing() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.onTable(world.readyMatch(started));
        CompletedMatch event = world.completedMatch(ready, Side.RED, 5, 2, 1);
        world.completed.apply(event);
        int saves = world.repository.saves();

        MatchCompletedResult again = world.completed.apply(event);

        assertThat(again).isEqualTo(new MatchCompletedResult.Unchanged(started.id()));
        assertThat(world.repository.saves()).isEqualTo(saves);
        assertThat(rejectedOf(started)).isEmpty();
    }

    @Test
    void theSameMatchAgainIsUnchangedWhateverTableItClaims() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.onTable(world.readyMatch(started));
        world.completed.apply(from(AT_TABLE, ready, 1));
        int saves = world.repository.saves();

        MatchCompletedResult again = world.completed.apply(event(ORG_A, AT_A2, FOOSBALL, ready, ready.red().id(),
                ready.blue().id(), 1));

        assertThat(again).isEqualTo(new MatchCompletedResult.Unchanged(started.id()));
        assertThat(world.repository.saves()).isEqualTo(saves);
        assertThat(rejectedOf(started)).isEmpty();
    }

    @Test
    void theSameMatchFromAnotherOrganizationIsStillRejected() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.onTable(world.readyMatch(started));
        world.completed.apply(from(AT_TABLE, ready, 1));
        CompletedMatch foreign = event(ORG_B, AT_TABLE, CHESS, ready, ready.red().id(), ready.blue().id(), 1);

        MatchCompletedResult result = world.completed.apply(foreign);

        assertThat(rejectedBecause(result)).isEqualTo(RejectionReason.OTHER_TENANT);
        assertThat(rejectedOf(started)).containsExactly(storedAs(foreign, RejectionReason.OTHER_TENANT));
    }

    @Test
    void aMatchOutsideAnyTournamentIsIgnored() {
        Tournament started = world.started(2);
        TournamentMatch ready = world.readyMatch(started);
        CompletedMatch friendly = new CompletedMatch(ORG_A, VENUE, TABLE, CHESS, new MatchId(new UUID(30, 1)), null,
                false, Side.RED, ready.red().id(), ready.blue().id(), 5, 2, NOW.plus(ENDED));
        int locks = world.repository.lockedLoads().size();

        MatchCompletedResult result = world.completed.apply(friendly);

        assertThat(result).isInstanceOf(MatchCompletedResult.Ignored.class);
        assertThat(world.repository.lockedLoads()).hasSize(locks);
        assertThat(world.rejected.size()).isZero();
    }

    @Test
    void aCancelledMatchIsIgnoredAndTheTournamentMatchStaysReady() {
        Tournament started = world.started(2);
        TournamentMatch ready = world.readyMatch(started);
        CompletedMatch cancelled = new CompletedMatch(ORG_A, null, null, null, new MatchId(new UUID(30, 1)), ready.id(),
                true, null, ready.red().id(), ready.blue().id(), 0, 0, NOW.plus(ENDED));
        int saves = world.repository.saves();

        MatchCompletedResult result = world.completed.apply(cancelled);

        assertThat(result).isInstanceOf(MatchCompletedResult.Ignored.class);
        assertThat(world.repository.saves()).isEqualTo(saves);
        assertThat(stored(started, ready).status()).isEqualTo(TournamentMatchStatus.READY);
        assertThat(world.rejected.size()).isZero();
    }

    @Test
    void aTournamentMatchThatDoesNotExistIsDiscarded() {
        world.started(2);
        CompletedMatch event = new CompletedMatch(ORG_A, VENUE, TABLE, CHESS, new MatchId(new UUID(30, 1)),
                new TournamentMatchId(new UUID(9, 9)), false, Side.RED, null, null, 5, 2, NOW.plus(ENDED));

        assertThat(discardedBecause(world.completed.apply(event))).isEqualTo("The tournament match does not exist");
        assertThat(world.rejected.size()).isZero();
    }

    @Test
    void aResultFromAnotherOrganizationIsRejected() {
        Tournament started = world.started(2);
        TournamentMatch ready = world.onTable(world.readyMatch(started));
        CompletedMatch foreign = event(ORG_B, AT_TABLE, CHESS, ready, ready.red().id(), ready.blue().id(), 1);
        int saves = world.repository.saves();

        MatchCompletedResult result = world.completed.apply(foreign);

        assertThat(result).isEqualTo(new MatchCompletedResult.Rejected(started.id(), RejectionReason.OTHER_TENANT));
        assertThat(world.repository.saves()).isEqualTo(saves);
        assertThat(rejectedOf(started)).containsExactly(storedAs(foreign, RejectionReason.OTHER_TENANT));
    }

    @Test
    void aResultForAMatchNotOnATableIsRejected() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.readyMatch(started);
        CompletedMatch event = from(AT_TABLE, ready, 1);
        int saves = world.repository.saves();

        MatchCompletedResult result = world.completed.apply(event);

        assertThat(result).isEqualTo(new MatchCompletedResult.Rejected(started.id(),
                RejectionReason.NOT_ON_A_TABLE));
        assertThat(world.repository.saves()).isEqualTo(saves);
        assertThat(stored(started, ready).status()).isEqualTo(TournamentMatchStatus.READY);
        assertThat(rejectedOf(started)).containsExactly(storedAs(event, RejectionReason.NOT_ON_A_TABLE));
    }

    @Test
    void aResultFromAnotherTableIsRejected() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.onTable(world.readyMatch(started));
        List<CompletedMatch> events = List.of(
                from(new MatchTable(VENUE, FOOSBALL_TABLE), ready, 1),
                from(AT_A2, ready, 2),
                from(new MatchTable(VENUE_B, TABLE), ready, 3),
                from(new MatchTable(VENUE_B, TABLE_B), ready, 4),
                new CompletedMatch(ORG_A, VENUE, null, CHESS, new MatchId(new UUID(30, 5)), ready.id(), false,
                        Side.RED, ready.red().id(), ready.blue().id(), 5, 2, NOW.plus(ENDED)),
                from(null, ready, 6));
        int saves = world.repository.saves();

        List<MatchCompletedResult> results = events.stream().map(world.completed::apply).toList();

        assertThat(results).allSatisfy(result -> assertThat(rejectedBecause(result))
                .isEqualTo(RejectionReason.OTHER_TABLE));
        assertThat(world.repository.saves()).isEqualTo(saves);
        assertThat(stored(started, ready).status()).isEqualTo(TournamentMatchStatus.READY);
        assertThat(rejectedOf(started)).containsExactlyInAnyOrderElementsOf(events.stream()
                .map(event -> storedAs(event, RejectionReason.OTHER_TABLE)).toList());
    }

    @Test
    void aResultOfAnotherGameIsRejected() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.onTable(world.readyMatch(started));
        CompletedMatch foosball = event(ORG_A, AT_TABLE, FOOSBALL, ready, ready.red().id(), ready.blue().id(), 1);
        CompletedMatch noGame = event(ORG_A, AT_TABLE, null, ready, ready.red().id(), ready.blue().id(), 2);
        int saves = world.repository.saves();

        assertThat(rejectedBecause(world.completed.apply(foosball))).isEqualTo(RejectionReason.OTHER_GAME);
        assertThat(rejectedBecause(world.completed.apply(noGame))).isEqualTo(RejectionReason.OTHER_GAME);
        assertThat(world.repository.saves()).isEqualTo(saves);
        assertThat(rejectedOf(started)).containsExactly(storedAs(foosball, RejectionReason.OTHER_GAME),
                storedAs(noGame, RejectionReason.OTHER_GAME));
    }

    @Test
    void aResultOfOtherParticipantsIsRejected() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.onTable(world.readyMatch(started));
        List<CompletedMatch> events = List.of(
                eventOf(ready, ready.blue().id(), ready.red().id(), 1),
                eventOf(ready, null, ready.blue().id(), 2),
                eventOf(ready, ready.red().id(), null, 3),
                eventOf(ready, ready.red().id(), new ParticipantId("someone-else"), 4));
        int saves = world.repository.saves();

        List<MatchCompletedResult> results = events.stream().map(world.completed::apply).toList();

        assertThat(results).allSatisfy(result -> assertThat(rejectedBecause(result))
                .isEqualTo(RejectionReason.OTHER_PARTICIPANTS));
        assertThat(world.repository.saves()).isEqualTo(saves);
        assertThat(rejectedOf(started)).containsExactlyInAnyOrderElementsOf(events.stream()
                .map(event -> storedAs(event, RejectionReason.OTHER_PARTICIPANTS)).toList());
    }

    @Test
    void aResultOfAMatchFromItsTableReplacesAManualOne() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.onTable(world.readyMatch(started));
        world.results.record(MANAGER_A, started.id(), ready.id(), new ManualResult(Side.RED, 3, 1));
        CompletedMatch event = world.completedMatch(ready, Side.RED, 5, 2, 1);

        MatchCompletedResult result = world.completed.apply(event);

        assertThat(result).isEqualTo(new MatchCompletedResult.Applied(started.id()));
        assertThat(stored(started, ready).outcome().source()).isEqualTo(ResultSource.MATCH);
        assertThat(stored(started, ready).outcome().matchId()).isEqualTo(event.matchId());
        assertThat(stored(started, ready).outcome().playedAt()).isEqualTo(ready.table());
        assertThat(rejectedOf(started)).isEmpty();
    }

    @Test
    void aResultOfAMatchFromAnotherTableDoesNotReplaceAManualOne() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.onTable(world.readyMatch(started));
        world.results.record(MANAGER_A, started.id(), ready.id(), new ManualResult(Side.RED, 3, 1));
        CompletedMatch event = world.completedMatch(ready, Side.RED, 5, 2, 1);
        CompletedMatch elsewhere = new CompletedMatch(event.tenantId(), VENUE_A2, TABLE_A2, event.gameTypeId(),
                event.matchId(), event.tournamentMatchId(), false, event.winnerSide(), event.red(), event.blue(),
                event.redScore(), event.blueScore(), event.endedAt());

        MatchCompletedResult result = world.completed.apply(elsewhere);

        assertThat(result).isEqualTo(new MatchCompletedResult.Rejected(started.id(), RejectionReason.OTHER_TABLE));
        assertThat(stored(started, ready).outcome().source()).isEqualTo(ResultSource.MANUAL);
    }

    @Test
    void anotherMatchForAPlayedMatchIsRejectedAsAlreadyPlayed() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.onTable(world.readyMatch(started));
        world.completed.apply(world.completedMatch(ready, Side.RED, 5, 2, 1));
        CompletedMatch second = world.completedMatch(ready, Side.BLUE, 1, 5, 2);
        int saves = world.repository.saves();

        MatchCompletedResult result = world.completed.apply(second);

        assertThat(result).isEqualTo(new MatchCompletedResult.Rejected(started.id(),
                RejectionReason.ALREADY_PLAYED));
        assertThat(world.repository.saves()).isEqualTo(saves);
        assertThat(stored(started, ready).outcome().matchId()).isEqualTo(new MatchId(new UUID(30, 1)));
        assertThat(rejectedOf(started)).containsExactly(storedAs(second, RejectionReason.ALREADY_PLAYED));
    }

    @Test
    void aMatchStillWaitingForItsParticipantsIsNotOnATable() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.onTable(world.readyMatch(started));
        TournamentMatch finalMatch = world.matchAt(started, 2, 0);
        int saves = world.repository.saves();

        MatchCompletedResult result = world.completed.apply(eventOf(finalMatch, ready.red().id(),
                ready.blue().id(), 1));

        assertThat(rejectedBecause(result)).isEqualTo(RejectionReason.NOT_ON_A_TABLE);
        assertThat(world.repository.saves()).isEqualTo(saves);
    }

    @Test
    void theFirstReasonFoundIsTheOneKept() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.onTable(world.matchAt(started, 1, 0));
        TournamentMatch played = world.onTable(world.matchAt(started, 1, 1));
        world.completed.apply(world.completedMatch(played, Side.RED, 5, 2, 90));
        TournamentMatch waiting = world.matchAt(started, 2, 0);
        MatchTable elsewhere = new MatchTable(VENUE_B, TABLE_B);
        ParticipantId stranger = new ParticipantId("someone-else");

        assertThat(rejectedBecause(world.completed.apply(event(ORG_B, elsewhere, FOOSBALL, played, stranger, null,
                1)))).isEqualTo(RejectionReason.OTHER_TENANT);
        assertThat(rejectedBecause(world.completed.apply(event(ORG_A, elsewhere, FOOSBALL, played, stranger, null,
                2)))).isEqualTo(RejectionReason.ALREADY_PLAYED);
        assertThat(rejectedBecause(world.completed.apply(event(ORG_A, elsewhere, FOOSBALL, waiting, stranger, null,
                3)))).isEqualTo(RejectionReason.NOT_ON_A_TABLE);
        assertThat(rejectedBecause(world.completed.apply(event(ORG_A, elsewhere, FOOSBALL, ready, stranger, null,
                4)))).isEqualTo(RejectionReason.OTHER_TABLE);
        assertThat(rejectedBecause(world.completed.apply(event(ORG_A, AT_TABLE, FOOSBALL, ready, stranger, null,
                5)))).isEqualTo(RejectionReason.OTHER_GAME);
        assertThat(rejectedBecause(world.completed.apply(event(ORG_A, AT_TABLE, CHESS, ready, stranger, null,
                6)))).isEqualTo(RejectionReason.OTHER_PARTICIPANTS);
        assertThat(rejectedOf(started)).hasSize(6);
    }

    @Test
    void aRejectedResultKeepsWhatTheMatchServiceSentAndWhenItArrived() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.onTable(world.readyMatch(started));
        world.clock.advance(Duration.ofHours(1));
        CompletedMatch event = new CompletedMatch(ORG_A, VENUE_A2, TABLE_A2, CHESS, new MatchId(new UUID(30, 7)),
                ready.id(), false, Side.BLUE, ready.red().id(), ready.blue().id(), 3, 6, NOW.plus(ENDED));

        world.completed.apply(event);

        RejectedResult stored = rejectedOf(started).get(0);
        assertThat(stored.matchId()).isEqualTo(new MatchId(new UUID(30, 7)));
        assertThat(stored.tournamentMatchId()).isEqualTo(ready.id());
        assertThat(stored.reason()).isEqualTo(RejectionReason.OTHER_TABLE);
        assertThat(stored.venueId()).isEqualTo(VENUE_A2);
        assertThat(stored.tableId()).isEqualTo(TABLE_A2);
        assertThat(stored.gameTypeId()).isEqualTo(CHESS);
        assertThat(stored.winnerSide()).isEqualTo(Side.BLUE);
        assertThat(stored.red()).isEqualTo(ready.red().id());
        assertThat(stored.blue()).isEqualTo(ready.blue().id());
        assertThat(stored.redScore()).isEqualTo(3);
        assertThat(stored.blueScore()).isEqualTo(6);
        assertThat(stored.endedAt()).isEqualTo(NOW.plus(ENDED));
        assertThat(stored.receivedAt()).isEqualTo(NOW.plusSeconds(3600));
    }

    @Test
    void theSameRejectedMatchTwiceIsStoredOnce() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.readyMatch(started);
        CompletedMatch event = from(AT_TABLE, ready, 1);
        world.completed.apply(event);
        RejectedResult first = rejectedOf(started).get(0);
        world.clock.advance(Duration.ofHours(1));

        MatchCompletedResult again = world.completed.apply(event);

        assertThat(rejectedBecause(again)).isEqualTo(RejectionReason.NOT_ON_A_TABLE);
        assertThat(world.rejected.size()).isEqualTo(1);
        assertThat(rejectedOf(started)).containsExactly(first);
        assertThat(first.receivedAt()).isEqualTo(NOW);
    }

    @Test
    void aRejectedMatchStaysRejectedWhenItComesAgainAfterTheMatchIsPutOnTheTable() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.readyMatch(started);
        CompletedMatch event = from(AT_TABLE, ready, 1);
        world.completed.apply(event);
        world.onTable(ready);
        int saves = world.repository.saves();

        MatchCompletedResult again = world.completed.apply(event);

        assertThat(rejectedBecause(again)).isEqualTo(RejectionReason.NOT_ON_A_TABLE);
        assertThat(stored(started, ready).outcome()).isNull();
        assertThat(world.repository.saves()).isEqualTo(saves);
    }

    @Test
    void aResultFromTheTableThatTheBracketCanNoLongerTakeIsKeptAsAlreadyPlayed() {
        Tournament started = world.started(4);
        TournamentMatch first = world.onTable(world.matchAt(started, 1, 0));
        TournamentMatch second = world.matchAt(started, 1, 1);
        world.results.record(MANAGER_A, started.id(), first.id(), new ManualResult(Side.RED, 5, 1));
        world.results.record(MANAGER_A, started.id(), second.id(), new ManualResult(Side.RED, 5, 1));
        TournamentMatch last = world.matchAt(world.reload(started.id()), 2, 0);
        world.results.record(MANAGER_A, started.id(), last.id(), new ManualResult(Side.RED, 5, 3));
        CompletedMatch event = new CompletedMatch(ORG_A, VENUE, AT_TABLE.tableId(), CHESS,
                new MatchId(new UUID(30, 9)), first.id(), false, Side.BLUE, first.red().id(), first.blue().id(), 2,
                5, NOW.plus(ENDED));

        MatchCompletedResult result = world.completed.apply(event);

        assertThat(rejectedBecause(result)).isEqualTo(RejectionReason.ALREADY_PLAYED);
        assertThat(stored(started, first).outcome().source()).isEqualTo(ResultSource.MANUAL);
        assertThat(rejectedOf(started)).containsExactly(storedAs(event, RejectionReason.ALREADY_PLAYED));
    }

    @Test
    void aDrawIsDiscardedBecauseASingleEliminationHasNone() {
        Tournament started = world.started(2);
        TournamentMatch ready = world.onTable(world.readyMatch(started));
        int saves = world.repository.saves();

        MatchCompletedResult result = world.completed.apply(new CompletedMatch(ORG_A, VENUE, TABLE, CHESS,
                new MatchId(new UUID(30, 1)), ready.id(), false, null, ready.red().id(), ready.blue().id(), 2, 2,
                NOW.plus(ENDED)));

        assertThat(discardedBecause(result)).isEqualTo("A single elimination does not accept a draw");
        assertThat(world.repository.saves()).isEqualTo(saves);
        assertThat(world.rejected.size()).isZero();
    }

    @Test
    void aCancelledTournamentDiscardsTheResult() {
        Tournament started = world.started(2);
        TournamentMatch ready = world.onTable(world.readyMatch(started));
        world.tournaments.cancel(MANAGER_A, started.id());

        MatchCompletedResult result = world.completed.apply(world.completedMatch(ready, Side.RED, 5, 2, 1));

        assertThat(discardedBecause(result)).isEqualTo("The tournament is not in progress");
        assertThat(world.rejected.size()).isZero();
    }

    @Test
    void applyingLocksTheTournament() {
        Tournament started = world.started(2);
        TournamentMatch ready = world.onTable(world.readyMatch(started));
        int before = world.repository.lockedLoads().size();

        world.completed.apply(world.completedMatch(ready, Side.RED, 5, 2, 1));

        assertThat(world.repository.lockedLoads()).hasSize(before + 1).endsWith(started.id());
    }
}
