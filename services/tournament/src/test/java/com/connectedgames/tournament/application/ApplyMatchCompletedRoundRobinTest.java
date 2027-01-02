package com.connectedgames.tournament.application;

import java.util.Set;

import org.junit.jupiter.api.Test;

import com.connectedgames.tournament.application.port.in.CompletedMatch;
import com.connectedgames.tournament.application.port.in.MatchCompletedResult;
import com.connectedgames.tournament.application.port.in.NewRegistration;
import com.connectedgames.tournament.application.port.in.NewTournament;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.match.TournamentMatch;
import com.connectedgames.tournament.domain.standing.ScoringPolicy;
import com.connectedgames.tournament.domain.tournament.RoundRobinSpec;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentStatus;

import static com.connectedgames.tournament.application.AppFixtures.CHESS;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_A;
import static com.connectedgames.tournament.application.AppFixtures.ORG_A;
import static com.connectedgames.tournament.application.AppFixtures.VENUE;
import static com.connectedgames.tournament.application.AppFixtures.playerCaller;
import static com.connectedgames.tournament.application.AppFixtures.tableFor;
import static org.assertj.core.api.Assertions.assertThat;

class ApplyMatchCompletedRoundRobinTest {

    private final Harness world = new Harness();

    private Tournament runningRoundRobin(int players) {
        Tournament draft = world.tournaments.create(MANAGER_A, new NewTournament(ORG_A, Set.of(VENUE), CHESS, "League", null,
                new RoundRobinSpec(1), ScoringPolicy.DEFAULT, 2, null, null, null));
        TournamentId id = draft.id();
        world.tournaments.publish(MANAGER_A, id);
        for (int index = 1; index <= players; index++) {
            world.registrations.register(playerCaller(index), id, new NewRegistration("Player " + index, null));
        }
        world.tournaments.start(MANAGER_A, id);
        return world.reload(id);
    }

    @Test
    void aDrawOfTheMatchServiceIsRecorded() {
        Tournament running = runningRoundRobin(3);
        TournamentMatch match = world.onTable(world.readyMatch(running));

        MatchCompletedResult result = world.completed.apply(world.completedMatch(match, null, 2, 2, 1));

        assertThat(result).isInstanceOf(MatchCompletedResult.Applied.class);
        TournamentMatch stored = world.reload(running.id()).bracket().find(match.id()).orElseThrow();
        assertThat(stored.outcome().isDraw()).isTrue();
        assertThat(stored.outcome().redScore()).isEqualTo(2);
        assertThat(stored.outcome().playedAt()).isEqualTo(tableFor(CHESS));
    }

    @Test
    void theSameDrawTwiceChangesNothing() {
        Tournament running = runningRoundRobin(3);
        TournamentMatch match = world.onTable(world.readyMatch(running));
        CompletedMatch event = world.completedMatch(match, null, 2, 2, 1);
        world.completed.apply(event);
        int saves = world.repository.saves();

        MatchCompletedResult again = world.completed.apply(event);

        assertThat(again).isInstanceOf(MatchCompletedResult.Unchanged.class);
        assertThat(world.repository.saves()).isEqualTo(saves);
    }

    @Test
    void theLastMatchCompletesTheTournament() {
        Tournament running = runningRoundRobin(3);
        long number = 1;

        for (TournamentMatch match : running.bracket().matches()) {
            world.onTable(match);
            MatchCompletedResult result = world.completed.apply(world.completedMatch(match, null, 1, 1, number++));
            assertThat(result).isInstanceOf(MatchCompletedResult.Applied.class);
        }

        assertThat(world.reload(running.id()).status()).isEqualTo(TournamentStatus.COMPLETED);
    }

    @Test
    void aDrawInASingleEliminationIsStillDiscarded() {
        Tournament running = world.started(4);
        TournamentMatch match = world.onTable(world.readyMatch(running));

        MatchCompletedResult result = world.completed.apply(world.completedMatch(match, null, 1, 1, 1));

        assertThat(result).isInstanceOf(MatchCompletedResult.Discarded.class);
    }
}
