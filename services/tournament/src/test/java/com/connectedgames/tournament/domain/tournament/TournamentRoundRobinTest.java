package com.connectedgames.tournament.domain.tournament;

import java.util.HashSet;
import java.util.List;
import java.util.OptionalInt;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.connectedgames.tournament.domain.ResultSource;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.bracket.BracketKind;
import com.connectedgames.tournament.domain.match.Outcome;
import com.connectedgames.tournament.domain.match.TournamentMatch;
import com.connectedgames.tournament.domain.registration.Registration;
import com.connectedgames.tournament.domain.standing.RoundRobinStandings;
import com.connectedgames.tournament.domain.standing.ScoringPolicy;
import com.connectedgames.tournament.domain.standing.Standing;

import static com.connectedgames.tournament.domain.tournament.TournamentFixtures.NOW;
import static com.connectedgames.tournament.domain.tournament.TournamentFixtures.details;
import static com.connectedgames.tournament.domain.tournament.TournamentFixtures.ids;
import static com.connectedgames.tournament.domain.tournament.TournamentFixtures.openWith;
import static com.connectedgames.tournament.domain.tournament.TournamentFixtures.result;
import static com.connectedgames.tournament.domain.tournament.TournamentFixtures.roundRobinSetup;
import static com.connectedgames.tournament.domain.tournament.TournamentFixtures.solo;
import static com.connectedgames.tournament.domain.tournament.TournamentFixtures.started;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TournamentRoundRobinTest {

    private static Tournament open(int players, int legs) {
        return openWith(details(), roundRobinSetup(legs), players);
    }

    private static Tournament running(int players, int legs) {
        return open(players, legs).start(NOW.plusSeconds(100), ids(), new Random(1));
    }

    private static Outcome manualDraw() {
        return new Outcome(null, 1, 1, ResultSource.MANUAL, null, NOW.plusSeconds(200));
    }

    @Test
    void startingBuildsTheWholeSchedule() {
        Tournament tournament = running(4, 1);

        assertThat(tournament.status()).isEqualTo(TournamentStatus.IN_PROGRESS);
        assertThat(tournament.bracket().kind()).isEqualTo(BracketKind.ROUND_ROBIN);
        assertThat(tournament.bracket().matches()).hasSize(6);
        assertThat(tournament.startedAt()).isEqualTo(NOW.plusSeconds(100));
        assertThat(tournament.currentRound()).isEqualTo(OptionalInt.of(1));
    }

    @Test
    void everyRegisteredParticipantPlaysEveryOther() {
        Tournament tournament = running(5, 1);

        Set<Set<String>> pairs = new HashSet<>();
        for (TournamentMatch match : tournament.bracket().matches()) {
            pairs.add(Set.of(match.red().id().value(), match.blue().id().value()));
        }
        assertThat(pairs).hasSize(10);
        Set<String> participants = new HashSet<>();
        tournament.registrations().forEach(registration -> participants.add(registration.participantId().value()));
        pairs.forEach(pair -> assertThat(participants).containsAll(pair));
    }

    @Test
    void twoLegsDoubleTheMatches() {
        Tournament tournament = running(4, 2);

        assertThat(tournament.bracket().matches()).hasSize(12);
        assertThat(tournament.bracket().rounds()).isEqualTo(6);
    }

    @Test
    void theDrawOfTheScheduleFollowsTheGenerator() {
        Tournament open = open(8, 1);

        Tournament first = open.start(NOW, ids(), new Random(1));
        Tournament again = open.start(NOW, ids(), new Random(1));
        Tournament other = open.start(NOW, ids(), new Random(2));

        assertThat(again.bracket()).isEqualTo(first.bracket());
        assertThat(other.bracket()).isNotEqualTo(first.bracket());
    }

    @Test
    void itStartsWithTheMinimumOfParticipants() {
        Tournament open = openWith(details(3, null), roundRobinSetup(1), 2);

        assertThatThrownBy(() -> open.start(NOW, ids(), new Random(1))).isInstanceOf(TournamentConflictException.class);
    }

    @Test
    void itDoesNotFinishUntilTheLastMatch() {
        Tournament tournament = running(4, 1);
        List<TournamentMatch> matches = tournament.bracket().matches();

        Tournament current = tournament;
        for (int index = 0; index < matches.size() - 1; index++) {
            current = current.recordResult(matches.get(index).id(), result(Side.RED, 2, 1), NOW.plusSeconds(300));
            assertThat(current.status()).isEqualTo(TournamentStatus.IN_PROGRESS);
            assertThat(current.completedAt()).isNull();
        }
        current = current.recordResult(matches.get(matches.size() - 1).id(), result(Side.BLUE, 0, 3),
                NOW.plusSeconds(400));

        assertThat(current.status()).isEqualTo(TournamentStatus.COMPLETED);
        assertThat(current.completedAt()).isEqualTo(NOW.plusSeconds(400));
        assertThat(current.currentRound()).isEmpty();
    }

    @Test
    void aDrawIsRecorded() {
        Tournament tournament = running(4, 1);
        TournamentMatch first = tournament.bracket().matches().get(0);

        Tournament updated = tournament.recordResult(first.id(), manualDraw(), NOW.plusSeconds(200));

        assertThat(updated.status()).isEqualTo(TournamentStatus.IN_PROGRESS);
        assertThat(updated.bracket().find(first.id()).orElseThrow().outcome().isDraw()).isTrue();
    }

    @Test
    void aWholeTournamentOfDrawsCompletes() {
        Tournament current = running(3, 1);
        for (TournamentMatch match : current.bracket().matches()) {
            current = current.recordResult(match.id(), manualDraw(), NOW.plusSeconds(200));
        }

        assertThat(current.status()).isEqualTo(TournamentStatus.COMPLETED);
        assertThat(current.standings()).allSatisfy(standing -> assertThat(standing.rank()).isEqualTo(1));
    }

    @Test
    void theCurrentRoundMovesOnWhenARoundIsPlayed() {
        Tournament tournament = running(4, 1);
        Tournament current = tournament;
        for (TournamentMatch match : tournament.bracket().matches()) {
            if (match.round() == 1) {
                current = current.recordResult(match.id(), result(Side.RED, 1, 0), NOW.plusSeconds(200));
            }
        }

        assertThat(current.currentRound()).isEqualTo(OptionalInt.of(2));
    }

    @Test
    void aManualResultCanBeCorrectedAfterTheEnd() {
        Outcome manual = new Outcome(Side.RED, 2, 1, ResultSource.MANUAL, null, NOW.plusSeconds(500));
        Tournament withManual = running(3, 1);
        for (TournamentMatch match : withManual.bracket().matches()) {
            withManual = withManual.recordResult(match.id(), manual, NOW.plusSeconds(500));
        }

        TournamentMatch first = withManual.bracket().matches().get(0);

        Tournament corrected = withManual.recordResult(first.id(), manualDraw(), NOW.plusSeconds(600));

        assertThat(withManual.status()).isEqualTo(TournamentStatus.COMPLETED);
        assertThat(corrected.status()).isEqualTo(TournamentStatus.COMPLETED);
        assertThat(corrected.completedAt()).isEqualTo(withManual.completedAt());
        assertThat(corrected.bracket().find(first.id()).orElseThrow().outcome().isDraw()).isTrue();
    }

    @Test
    void aSingleEliminationStillRefusesADraw() {
        Tournament tournament = started(4);
        TournamentMatch first = tournament.bracket().matches().get(0);

        assertThatIllegalArgumentException()
                .isThrownBy(() -> tournament.recordResult(first.id(), manualDraw(), NOW.plusSeconds(200)));
    }

    @Test
    void thereAreNoStandingsBeforeTheStart() {
        assertThat(open(4, 1).standings()).isEmpty();
    }

    @Test
    void theStandingsStartLevel() {
        List<Standing> standings = running(4, 1).standings();

        assertThat(standings).hasSize(4);
        assertThat(standings).allSatisfy(standing -> {
            assertThat(standing.rank()).isEqualTo(1);
            assertThat(standing.played()).isZero();
        });
    }

    @Test
    void theStandingsFollowTheResults() {
        Tournament tournament = running(4, 1);
        Tournament current = tournament;
        for (TournamentMatch match : tournament.bracket().matches()) {
            Side winner = match.red().id().value().equals(solo(1).participantId().value()) ? Side.RED : Side.BLUE;
            if (match.blue().id().value().equals(solo(1).participantId().value())
                    || match.red().id().value().equals(solo(1).participantId().value())) {
                current = current.recordResult(match.id(), result(winner, winner == Side.RED ? 2 : 0,
                        winner == Side.RED ? 0 : 2), NOW.plusSeconds(200));
            }
        }

        List<Standing> standings = current.standings();

        assertThat(standings.get(0).entrant().id()).isEqualTo(solo(1).participantId());
        assertThat(standings.get(0).wins()).isEqualTo(3);
        assertThat(standings.get(0).points()).isEqualByComparingTo("9");
        assertThat(standings).isEqualTo(RoundRobinStandings.of(current.bracket(), ScoringPolicy.DEFAULT));
    }

    @Test
    void aRoundRobinHoldsAtMostThirtyTwoParticipants() {
        Tournament full = open(32, 1);

        assertThatThrownBy(() -> full.register(solo(33), NOW))
                .isInstanceOf(TournamentConflictException.class)
                .hasMessageContaining("full");
        assertThat(full.registeredCount()).isEqualTo(32);
    }

    @Test
    void theMaximumOfTheDetailsCannotRaiseTheLimitOfTheFormat() {
        Tournament full = openWith(details(2, 40), roundRobinSetup(1), 32);

        assertThatThrownBy(() -> full.register(solo(33), NOW)).isInstanceOf(TournamentConflictException.class);
    }

    @Test
    void aLowerMaximumStillApplies() {
        Tournament full = openWith(details(2, 5), roundRobinSetup(1), 5);

        assertThatThrownBy(() -> full.register(solo(6), NOW)).isInstanceOf(TournamentConflictException.class);
    }

    @Test
    void aSingleEliminationStillTakesMoreThanThirtyTwo() {
        Tournament open = openWith(40);

        assertThat(open.register(solo(41), NOW).registeredCount()).isEqualTo(41);
    }

    @Test
    void moreThanThirtyTwoRegistrationsAreNotARoundRobin() {
        List<Registration> registrations = IntStream.rangeClosed(1, 33).mapToObj(TournamentFixtures::solo).toList();

        assertThatIllegalArgumentException().isThrownBy(() -> new Tournament(TournamentFixtures.TOURNAMENT,
                TournamentFixtures.ORGANIZATION, details(), roundRobinSetup(1), TournamentStatus.REGISTRATION_OPEN,
                registrations, null, NOW, null, null));
    }

    @Test
    void theMaximumCannotGoBelowWhoIsRegisteredEvenAboveTheFormatLimit() {
        Tournament full = open(32, 1);

        assertThat(full.edit(details(2, 40)).registeredCount()).isEqualTo(32);
        assertThatThrownBy(() -> full.edit(details(2, 31))).isInstanceOf(TournamentConflictException.class);
    }

    @Test
    void aStartedRoundRobinCanBeCancelledKeepingTheSchedule() {
        Tournament tournament = running(4, 1);

        Tournament cancelled = tournament.cancel();

        assertThat(cancelled.status()).isEqualTo(TournamentStatus.CANCELLED);
        assertThat(cancelled.bracket()).isEqualTo(tournament.bracket());
    }

    @Test
    void aDraftCanBecomeARoundRobin() {
        Tournament draft = TournamentFixtures.draft();

        Tournament changed = draft.reconfigure(roundRobinSetup(2));

        assertThat(changed.setup().format()).isEqualTo(new RoundRobinSpec(2));
    }
}
