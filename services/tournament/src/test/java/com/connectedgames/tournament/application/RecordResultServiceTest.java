package com.connectedgames.tournament.application;

import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import com.connectedgames.tournament.application.port.in.Caller;
import com.connectedgames.tournament.application.port.in.ManualResult;
import com.connectedgames.tournament.domain.ResultSource;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.bracket.ResultNotAllowedException;
import com.connectedgames.tournament.domain.bracket.UnknownTournamentMatchException;
import com.connectedgames.tournament.domain.match.MatchTable;
import com.connectedgames.tournament.domain.match.TournamentMatch;
import com.connectedgames.tournament.domain.match.TournamentMatchStatus;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentConflictException;
import com.connectedgames.tournament.domain.tournament.TournamentStatus;

import static com.connectedgames.tournament.application.AppFixtures.ADMIN;
import static com.connectedgames.tournament.application.AppFixtures.CHESS;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_A;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_A2;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_B;
import static com.connectedgames.tournament.application.AppFixtures.NOBODY;
import static com.connectedgames.tournament.application.AppFixtures.NOW;
import static com.connectedgames.tournament.application.AppFixtures.ORG_A;
import static com.connectedgames.tournament.application.AppFixtures.TABLE;
import static com.connectedgames.tournament.application.AppFixtures.TABLE_A2;
import static com.connectedgames.tournament.application.AppFixtures.VENUE;
import static com.connectedgames.tournament.application.AppFixtures.VENUE_A2;
import static com.connectedgames.tournament.application.AppFixtures.playerCaller;
import static com.connectedgames.tournament.application.AppFixtures.tableFor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecordResultServiceTest {

    private static final MatchTable AT_A2 = new MatchTable(VENUE_A2, TABLE_A2);

    private final Harness world = new Harness();

    @Test
    void aManagerRecordsTheResultOfAReadyMatch() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.readyMatch(started);

        TournamentMatch recorded = world.results.record(MANAGER_A, started.id(), ready.id(),
                new ManualResult(Side.RED, 3, 1));

        assertThat(recorded.status()).isEqualTo(TournamentMatchStatus.COMPLETED);
        assertThat(recorded.outcome().source()).isEqualTo(ResultSource.MANUAL);
        assertThat(recorded.outcome().winnerSide()).isEqualTo(Side.RED);
        assertThat(recorded.outcome().redScore()).isEqualTo(3);
        assertThat(recorded.outcome().blueScore()).isEqualTo(1);
        assertThat(recorded.outcome().matchId()).isNull();
        assertThat(recorded.outcome().completedAt()).isEqualTo(NOW);
        assertThat(world.reload(started.id()).bracket().find(ready.id())).contains(recorded);
    }

    @Test
    void theWinnerGoesOnInTheBracket() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.readyMatch(started);

        world.results.record(MANAGER_A, started.id(), ready.id(), new ManualResult(Side.RED, 3, 1));

        TournamentMatch finalMatch = world.matchAt(world.reload(started.id()), 2, 0);
        assertThat(Stream.of(finalMatch.red(), finalMatch.blue())).contains(ready.red());
    }

    @Test
    void theCompletionTimeIsTheTimeOfTheCall() {
        Tournament started = world.started(2);
        world.clock.advance(Duration.ofHours(1));

        TournamentMatch recorded = world.results.record(MANAGER_A, started.id(), world.readyMatch(started).id(),
                new ManualResult(Side.BLUE, 0, 1));

        assertThat(recorded.outcome().completedAt()).isEqualTo(NOW.plusSeconds(3600));
    }

    @Test
    void theLastResultCompletesTheTournament() {
        Tournament started = world.started(2);
        world.clock.advance(Duration.ofHours(1));

        world.results.record(MANAGER_A, started.id(), world.readyMatch(started).id(),
                new ManualResult(Side.RED, 3, 1));

        Tournament completed = world.reload(started.id());
        assertThat(completed.status()).isEqualTo(TournamentStatus.COMPLETED);
        assertThat(completed.completedAt()).isEqualTo(NOW.plusSeconds(3600));
    }

    @Test
    void aResultThatIsNotTheLastLeavesTheTournamentInProgress() {
        Tournament started = world.started(4);

        world.results.record(MANAGER_A, started.id(), world.readyMatch(started).id(),
                new ManualResult(Side.RED, 3, 1));

        assertThat(world.reload(started.id()).status()).isEqualTo(TournamentStatus.IN_PROGRESS);
    }

    @Test
    void onlyAManagerOfTheOrganizationRecords() {
        Tournament started = world.started(2);
        TournamentMatchId match = world.readyMatch(started).id();
        int saves = world.repository.saves();

        assertThatThrownBy(() -> world.results.record(playerCaller(1), started.id(), match,
                new ManualResult(Side.RED, 3, 1))).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> world.results.record(MANAGER_B, started.id(), match,
                new ManualResult(Side.RED, 3, 1))).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> world.results.record(NOBODY, started.id(), match,
                new ManualResult(Side.RED, 3, 1))).isInstanceOf(ForbiddenException.class);
        assertThat(world.repository.saves()).isEqualTo(saves);
    }

    @Test
    void aTournamentThatHasNotStartedHasNoResults() {
        Tournament open = world.openWithPlayers(2);

        assertThatThrownBy(() -> world.results.record(MANAGER_A, open.id(), new TournamentMatchId(new UUID(9, 9)),
                new ManualResult(Side.RED, 3, 1))).isInstanceOf(TournamentConflictException.class);
    }

    @Test
    void aMatchThatDoesNotExistHasNoResult() {
        Tournament started = world.started(2);

        assertThatThrownBy(() -> world.results.record(MANAGER_A, started.id(), new TournamentMatchId(new UUID(9, 9)),
                new ManualResult(Side.RED, 3, 1))).isInstanceOf(UnknownTournamentMatchException.class);
    }

    @Test
    void aMatchWaitingForItsParticipantsHasNoResult() {
        Tournament started = world.started(4);
        TournamentMatch finalMatch = world.matchAt(started, 2, 0);

        assertThatThrownBy(() -> world.results.record(MANAGER_A, started.id(), finalMatch.id(),
                new ManualResult(Side.RED, 3, 1))).isInstanceOf(ResultNotAllowedException.class);
    }

    @Test
    void aDrawIsRefusedByASingleElimination() {
        Tournament started = world.started(2);

        assertThatIllegalArgumentException().isThrownBy(() -> world.results.record(MANAGER_A, started.id(),
                world.readyMatch(started).id(), new ManualResult(null, 2, 2)));
    }

    @Test
    void aNegativeScoreIsRefused() {
        Tournament started = world.started(2);

        assertThatIllegalArgumentException().isThrownBy(() -> world.results.record(MANAGER_A, started.id(),
                world.readyMatch(started).id(), new ManualResult(Side.RED, -1, 2)))
                .withMessage("A score cannot be negative");
    }

    @Test
    void theSameResultTwiceChangesNothing() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.readyMatch(started);
        TournamentMatch first = world.results.record(MANAGER_A, started.id(), ready.id(),
                new ManualResult(Side.RED, 3, 1));
        int saves = world.repository.saves();
        world.clock.advance(Duration.ofHours(1));

        TournamentMatch again = world.results.record(MANAGER_A, started.id(), ready.id(),
                new ManualResult(Side.RED, 3, 1));

        assertThat(again).isEqualTo(first);
        assertThat(world.repository.saves()).isEqualTo(saves);
    }

    @Test
    void aManualResultCanBeCorrected() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.readyMatch(started);
        world.results.record(MANAGER_A, started.id(), ready.id(), new ManualResult(Side.RED, 3, 1));

        TournamentMatch corrected = world.results.record(MANAGER_A, started.id(), ready.id(),
                new ManualResult(Side.BLUE, 1, 3));

        assertThat(corrected.outcome().winnerSide()).isEqualTo(Side.BLUE);
        TournamentMatch finalMatch = world.matchAt(world.reload(started.id()), 2, 0);
        assertThat(Stream.of(finalMatch.red(), finalMatch.blue())).contains(ready.blue()).doesNotContain(ready.red());
    }

    @Test
    void aResultFromAMatchCannotBeReplaced() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.onTable(world.readyMatch(started));
        world.completed.apply(world.completedMatch(ready, Side.RED, 5, 2, 1));

        assertThatThrownBy(() -> world.results.record(MANAGER_A, started.id(), ready.id(),
                new ManualResult(Side.BLUE, 1, 3))).isInstanceOf(ResultNotAllowedException.class);
    }

    @Test
    void aCancelledTournamentHasNoMoreResults() {
        Tournament started = world.started(2);
        world.tournaments.cancel(MANAGER_A, started.id());

        assertThatThrownBy(() -> world.results.record(MANAGER_A, started.id(), world.readyMatch(started).id(),
                new ManualResult(Side.RED, 3, 1))).isInstanceOf(TournamentConflictException.class);
    }

    @Test
    void aResultByHandKeepsTheTableOfTheMatch() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.onTable(world.readyMatch(started));

        TournamentMatch recorded = world.results.record(MANAGER_A, started.id(), ready.id(),
                new ManualResult(Side.RED, 3, 1));

        assertThat(recorded.table()).isEqualTo(tableFor(CHESS));
        assertThat(recorded.outcome().playedAt()).isEqualTo(tableFor(CHESS));
        assertThat(world.reload(started.id()).bracket().find(ready.id())).contains(recorded);
    }

    @Test
    void aResultByHandOfAMatchWithoutATableHasNoPlace() {
        Tournament started = world.started(4);

        TournamentMatch recorded = world.results.record(MANAGER_A, started.id(), world.readyMatch(started).id(),
                new ManualResult(Side.RED, 3, 1));

        assertThat(recorded.table()).isNull();
        assertThat(recorded.outcome().playedAt()).isNull();
    }

    @Test
    void theManagerOfTheVenueOfTheTableRecordsByHand() {
        Tournament started = world.startedOver(Set.of(VENUE, VENUE_A2), 4);
        TournamentMatch ready = world.onTable(world.readyMatch(started), AT_A2);

        TournamentMatch recorded = world.results.record(MANAGER_A2, started.id(), ready.id(),
                new ManualResult(Side.BLUE, 1, 3));

        assertThat(recorded.status()).isEqualTo(TournamentMatchStatus.COMPLETED);
        assertThat(recorded.outcome().source()).isEqualTo(ResultSource.MANUAL);
        assertThat(recorded.outcome().playedAt()).isEqualTo(AT_A2);
        assertThat(world.reload(started.id()).bracket().find(ready.id())).contains(recorded);
    }

    @Test
    void aManagerOfAnotherVenueOfTheTournamentCannotRecord() {
        Tournament started = world.startedOver(Set.of(VENUE, VENUE_A2), 8);
        TournamentMatch atVenue = world.onTable(world.matchAt(started, 1, 0), new MatchTable(VENUE, TABLE));
        TournamentMatch atA2 = world.onTable(world.matchAt(started, 1, 1), AT_A2);
        TournamentMatch withoutTable = world.matchAt(started, 1, 2);
        int saves = world.repository.saves();

        assertThatThrownBy(() -> world.results.record(MANAGER_A2, started.id(), atVenue.id(),
                new ManualResult(Side.RED, 3, 1))).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> world.results.record(MANAGER_A2, started.id(), withoutTable.id(),
                new ManualResult(Side.RED, 3, 1))).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> world.results.record(MANAGER_A, started.id(), atA2.id(),
                new ManualResult(Side.RED, 3, 1))).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> world.results.record(MANAGER_A, started.id(), withoutTable.id(),
                new ManualResult(Side.RED, 3, 1))).isInstanceOf(ForbiddenException.class);
        assertThat(world.repository.saves()).isEqualTo(saves);
    }

    @Test
    void theManagerOfEveryVenueRecordsAnyMatch() {
        Tournament started = world.startedOver(Set.of(VENUE, VENUE_A2), 8);
        TournamentMatch atA2 = world.onTable(world.matchAt(started, 1, 1), AT_A2);
        TournamentMatch withoutTable = world.matchAt(started, 1, 2);
        Caller both = new Caller(Map.of(VENUE, ORG_A, VENUE_A2, ORG_A), false, null);

        assertThat(world.results.record(both, started.id(), atA2.id(), new ManualResult(Side.RED, 3, 1))
                .status()).isEqualTo(TournamentMatchStatus.COMPLETED);
        assertThat(world.results.record(ADMIN, started.id(), withoutTable.id(), new ManualResult(Side.RED, 3, 1))
                .status()).isEqualTo(TournamentMatchStatus.COMPLETED);
    }

    @Test
    void recordingLocksTheTournament() {
        Tournament started = world.started(2);
        int before = world.repository.lockedLoads().size();

        world.results.record(MANAGER_A, started.id(), world.readyMatch(started).id(),
                new ManualResult(Side.RED, 3, 1));

        assertThat(world.repository.lockedLoads()).hasSize(before + 1);
    }
}
