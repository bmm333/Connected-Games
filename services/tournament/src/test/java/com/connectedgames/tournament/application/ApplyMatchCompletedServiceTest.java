package com.connectedgames.tournament.application;

import java.time.Duration;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import com.connectedgames.tournament.application.port.in.CompletedMatch;
import com.connectedgames.tournament.application.port.in.ManualResult;
import com.connectedgames.tournament.application.port.in.MatchCompletedResult;
import com.connectedgames.tournament.domain.MatchId;
import com.connectedgames.tournament.domain.ParticipantId;
import com.connectedgames.tournament.domain.ResultSource;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.match.TournamentMatch;
import com.connectedgames.tournament.domain.match.TournamentMatchStatus;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentStatus;

import static com.connectedgames.tournament.application.AppFixtures.MANAGER_A;
import static com.connectedgames.tournament.application.AppFixtures.NOW;
import static com.connectedgames.tournament.application.AppFixtures.ORG_A;
import static com.connectedgames.tournament.application.AppFixtures.ORG_B;
import static org.assertj.core.api.Assertions.assertThat;

class ApplyMatchCompletedServiceTest {

    private static final Duration ENDED = Duration.ofSeconds(600);

    private final Harness world = new Harness();

    private static String discardedBecause(MatchCompletedResult result) {
        assertThat(result).isInstanceOf(MatchCompletedResult.Discarded.class);
        return ((MatchCompletedResult.Discarded) result).reason();
    }

    private static CompletedMatch eventOf(TournamentMatch match, ParticipantId red, ParticipantId blue) {
        return new CompletedMatch(ORG_A, new MatchId(new UUID(30, 1)), match.id(), false, Side.RED, red, blue, 5, 2,
                NOW.plus(ENDED));
    }

    @Test
    void appliesTheResultOfAMatch() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.readyMatch(started);

        MatchCompletedResult result = world.completed.apply(world.completedMatch(ready, Side.RED, 5, 2, 1));

        assertThat(result).isEqualTo(new MatchCompletedResult.Applied(started.id()));
        TournamentMatch stored = world.reload(started.id()).bracket().find(ready.id()).orElseThrow();
        assertThat(stored.status()).isEqualTo(TournamentMatchStatus.COMPLETED);
        assertThat(stored.outcome().source()).isEqualTo(ResultSource.MATCH);
        assertThat(stored.outcome().matchId()).isEqualTo(new MatchId(new UUID(30, 1)));
        assertThat(stored.outcome().winnerSide()).isEqualTo(Side.RED);
        assertThat(stored.outcome().redScore()).isEqualTo(5);
        assertThat(stored.outcome().blueScore()).isEqualTo(2);
        assertThat(stored.outcome().completedAt()).isEqualTo(NOW.plus(ENDED));
    }

    @Test
    void theWinnerGoesOnInTheBracket() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.readyMatch(started);

        world.completed.apply(world.completedMatch(ready, Side.BLUE, 1, 5, 1));

        TournamentMatch finalMatch = world.matchAt(world.reload(started.id()), 2, 0);
        assertThat(Stream.of(finalMatch.red(), finalMatch.blue())).contains(ready.blue());
    }

    @Test
    void theLastMatchCompletesTheTournamentAtTheTimeOfTheCall() {
        Tournament started = world.started(2);
        world.clock.advance(Duration.ofHours(1));

        world.completed.apply(world.completedMatch(world.readyMatch(started), Side.RED, 5, 2, 1));

        Tournament completed = world.reload(started.id());
        assertThat(completed.status()).isEqualTo(TournamentStatus.COMPLETED);
        assertThat(completed.completedAt()).isEqualTo(NOW.plusSeconds(3600));
    }

    @Test
    void aRepeatedMessageChangesNothing() {
        Tournament started = world.started(4);
        CompletedMatch event = world.completedMatch(world.readyMatch(started), Side.RED, 5, 2, 1);
        world.completed.apply(event);
        int saves = world.repository.saves();

        MatchCompletedResult again = world.completed.apply(event);

        assertThat(again).isEqualTo(new MatchCompletedResult.Unchanged(started.id()));
        assertThat(world.repository.saves()).isEqualTo(saves);
    }

    @Test
    void aMatchOutsideAnyTournamentIsIgnored() {
        Tournament started = world.started(2);
        TournamentMatch ready = world.readyMatch(started);
        CompletedMatch friendly = new CompletedMatch(ORG_A, new MatchId(new UUID(30, 1)), null, false, Side.RED,
                ready.red().id(), ready.blue().id(), 5, 2, NOW.plus(ENDED));
        int locks = world.repository.lockedLoads().size();

        MatchCompletedResult result = world.completed.apply(friendly);

        assertThat(result).isInstanceOf(MatchCompletedResult.Ignored.class);
        assertThat(world.repository.lockedLoads()).hasSize(locks);
    }

    @Test
    void aCancelledMatchIsIgnoredAndTheTournamentMatchStaysReady() {
        Tournament started = world.started(2);
        TournamentMatch ready = world.readyMatch(started);
        CompletedMatch cancelled = new CompletedMatch(ORG_A, new MatchId(new UUID(30, 1)), ready.id(), true, null,
                ready.red().id(), ready.blue().id(), 0, 0, NOW.plus(ENDED));
        int saves = world.repository.saves();

        MatchCompletedResult result = world.completed.apply(cancelled);

        assertThat(result).isInstanceOf(MatchCompletedResult.Ignored.class);
        assertThat(world.repository.saves()).isEqualTo(saves);
        assertThat(world.reload(started.id()).bracket().find(ready.id()).orElseThrow().status())
                .isEqualTo(TournamentMatchStatus.READY);
    }

    @Test
    void aTournamentMatchThatDoesNotExistIsDiscarded() {
        world.started(2);
        CompletedMatch event = new CompletedMatch(ORG_A, new MatchId(new UUID(30, 1)),
                new TournamentMatchId(new UUID(9, 9)), false, Side.RED, null, null, 5, 2, NOW.plus(ENDED));

        assertThat(discardedBecause(world.completed.apply(event))).isEqualTo("The tournament match does not exist");
    }

    @Test
    void aTournamentOfAnotherOrganizationIsDiscarded() {
        Tournament started = world.started(2);
        TournamentMatch ready = world.readyMatch(started);
        CompletedMatch foreign = new CompletedMatch(ORG_B, new MatchId(new UUID(30, 1)), ready.id(), false, Side.RED,
                ready.red().id(), ready.blue().id(), 5, 2, NOW.plus(ENDED));
        int saves = world.repository.saves();

        assertThat(discardedBecause(world.completed.apply(foreign)))
                .isEqualTo("The tournament belongs to another organization");
        assertThat(world.repository.saves()).isEqualTo(saves);
    }

    @Test
    void theSidesMustBeTheOnesOfTheTournamentMatch() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.readyMatch(started);
        int saves = world.repository.saves();

        String message = "The participants are not those of the tournament match";
        assertThat(discardedBecause(world.completed.apply(eventOf(ready, ready.blue().id(), ready.red().id()))))
                .isEqualTo(message);
        assertThat(discardedBecause(world.completed.apply(eventOf(ready, null, ready.blue().id()))))
                .isEqualTo(message);
        assertThat(discardedBecause(world.completed.apply(eventOf(ready, ready.red().id(), null))))
                .isEqualTo(message);
        assertThat(discardedBecause(world.completed.apply(eventOf(ready, ready.red().id(),
                new ParticipantId("someone-else"))))).isEqualTo(message);
        assertThat(world.repository.saves()).isEqualTo(saves);
    }

    @Test
    void aMatchStillWaitingForItsParticipantsIsDiscarded() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.readyMatch(started);
        TournamentMatch finalMatch = world.matchAt(started, 2, 0);

        MatchCompletedResult result = world.completed
                .apply(eventOf(finalMatch, ready.red().id(), ready.blue().id()));

        assertThat(discardedBecause(result)).isEqualTo("The participants are not those of the tournament match");
    }

    @Test
    void aDrawIsDiscardedBecauseASingleEliminationHasNone() {
        Tournament started = world.started(2);
        TournamentMatch ready = world.readyMatch(started);
        int saves = world.repository.saves();

        MatchCompletedResult result = world.completed.apply(new CompletedMatch(ORG_A, new MatchId(new UUID(30, 1)),
                ready.id(), false, null, ready.red().id(), ready.blue().id(), 2, 2, NOW.plus(ENDED)));

        assertThat(discardedBecause(result)).isEqualTo("A single elimination does not accept a draw");
        assertThat(world.repository.saves()).isEqualTo(saves);
    }

    @Test
    void aResultOfAMatchReplacesAManualOne() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.readyMatch(started);
        world.results.record(MANAGER_A, started.id(), ready.id(), new ManualResult(Side.RED, 3, 1));

        MatchCompletedResult result = world.completed.apply(world.completedMatch(ready, Side.RED, 5, 2, 1));

        assertThat(result).isEqualTo(new MatchCompletedResult.Applied(started.id()));
        assertThat(world.reload(started.id()).bracket().find(ready.id()).orElseThrow().outcome().source())
                .isEqualTo(ResultSource.MATCH);
    }

    @Test
    void anotherMatchCannotReplaceTheResultOfAMatch() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.readyMatch(started);
        world.completed.apply(world.completedMatch(ready, Side.RED, 5, 2, 1));
        int saves = world.repository.saves();

        MatchCompletedResult result = world.completed.apply(world.completedMatch(ready, Side.BLUE, 1, 5, 2));

        assertThat(discardedBecause(result)).isEqualTo("The result of a match cannot be replaced");
        assertThat(world.repository.saves()).isEqualTo(saves);
    }

    @Test
    void aCancelledTournamentDiscardsTheResult() {
        Tournament started = world.started(2);
        world.tournaments.cancel(MANAGER_A, started.id());
        TournamentMatch ready = world.readyMatch(started);

        MatchCompletedResult result = world.completed.apply(world.completedMatch(ready, Side.RED, 5, 2, 1));

        assertThat(discardedBecause(result)).isEqualTo("The tournament is not in progress");
    }

    @Test
    void applyingLocksTheTournament() {
        Tournament started = world.started(2);
        int before = world.repository.lockedLoads().size();

        world.completed.apply(world.completedMatch(world.readyMatch(started), Side.RED, 5, 2, 1));

        assertThat(world.repository.lockedLoads()).hasSize(before + 1).endsWith(started.id());
    }
}
