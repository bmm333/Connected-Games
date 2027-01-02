package com.connectedgames.tournament.application;

import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import com.connectedgames.tournament.application.port.in.ManualResult;
import com.connectedgames.tournament.application.port.in.NewRegistration;
import com.connectedgames.tournament.application.port.in.NewTournament;
import com.connectedgames.tournament.domain.ParticipantId;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.match.Entrant;
import com.connectedgames.tournament.domain.standing.ScoringPolicy;
import com.connectedgames.tournament.domain.tournament.Seeding;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentConflictException;
import com.connectedgames.tournament.domain.tournament.TournamentStatus;

import static com.connectedgames.tournament.application.AppFixtures.CHESS;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_A;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_B;
import static com.connectedgames.tournament.application.AppFixtures.NOBODY;
import static com.connectedgames.tournament.application.AppFixtures.NOW;
import static com.connectedgames.tournament.application.AppFixtures.ORG_A;
import static com.connectedgames.tournament.application.AppFixtures.VENUE;
import static com.connectedgames.tournament.application.AppFixtures.elimination;
import static com.connectedgames.tournament.application.AppFixtures.playerCaller;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ManageTournamentServiceLifecycleTest {

    private final Harness world = new Harness();

    @Test
    void deletesADraft() {
        Tournament draft = world.draft();

        world.tournaments.delete(MANAGER_A, draft.id());

        assertThat(world.repository.findById(draft.id())).isEmpty();
        assertThat(world.repository.deletes()).isEqualTo(1);
    }

    @Test
    void aPublishedTournamentIsNotDeleted() {
        Tournament open = world.open();

        assertThatThrownBy(() -> world.tournaments.delete(MANAGER_A, open.id()))
                .isInstanceOf(TournamentConflictException.class);
        assertThat(world.repository.findById(open.id())).isPresent();
        assertThat(world.repository.deletes()).isZero();
    }

    @Test
    void onlyAManagerOfTheOrganizationDeletes() {
        Tournament open = world.open();

        assertThatThrownBy(() -> world.tournaments.delete(MANAGER_B, open.id()))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> world.tournaments.delete(playerCaller(1), open.id()))
                .isInstanceOf(ForbiddenException.class);
        assertThat(world.repository.deletes()).isZero();
    }

    @Test
    void theDraftOfAnotherOrganizationCannotBeDeletedNorSeen() {
        Tournament draft = world.draft();

        assertThatThrownBy(() -> world.tournaments.delete(MANAGER_B, draft.id()))
                .isInstanceOf(TournamentNotFoundException.class);
        assertThat(world.repository.findById(draft.id())).isPresent();
    }

    @Test
    void aTournamentThatDoesNotExistCannotBeDeleted() {
        assertThatThrownBy(() -> world.tournaments.delete(MANAGER_A, new TournamentId(new UUID(9, 9))))
                .isInstanceOf(TournamentNotFoundException.class);
    }

    @Test
    void publishesADraft() {
        Tournament draft = world.draft();

        Tournament published = world.tournaments.publish(MANAGER_A, draft.id());

        assertThat(published.status()).isEqualTo(TournamentStatus.REGISTRATION_OPEN);
        assertThat(world.repository.findById(draft.id())).contains(published);
    }

    @Test
    void publishingTwiceChangesNothing() {
        Tournament open = world.open();
        int saves = world.repository.saves();

        Tournament again = world.tournaments.publish(MANAGER_A, open.id());

        assertThat(again).isEqualTo(open);
        assertThat(world.repository.saves()).isEqualTo(saves);
    }

    @Test
    void aCancelledTournamentIsNotPublished() {
        Tournament draft = world.draft();
        world.tournaments.cancel(MANAGER_A, draft.id());

        assertThatThrownBy(() -> world.tournaments.publish(MANAGER_A, draft.id()))
                .isInstanceOf(TournamentConflictException.class);
    }

    @Test
    void onlyAManagerOfTheOrganizationPublishes() {
        Tournament draft = world.draft();

        assertThatThrownBy(() -> world.tournaments.publish(MANAGER_B, draft.id()))
                .isInstanceOf(TournamentNotFoundException.class);
        assertThatThrownBy(() -> world.tournaments.publish(NOBODY, draft.id()))
                .isInstanceOf(TournamentNotFoundException.class);
        Tournament open = world.open();
        assertThatThrownBy(() -> world.tournaments.publish(MANAGER_B, open.id()))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void startsATournamentAndCreatesTheMatches() {
        Tournament open = world.openWithPlayers(4);

        Tournament started = world.tournaments.start(MANAGER_A, open.id());

        assertThat(started.status()).isEqualTo(TournamentStatus.IN_PROGRESS);
        assertThat(started.bracket().matches()).hasSize(3);
        assertThat(world.repository.findById(open.id())).contains(started);
    }

    @Test
    void theStartTimeIsTheTimeOfTheCall() {
        Tournament open = world.openWithPlayers(2);
        world.clock.advance(Duration.ofHours(2));

        Tournament started = world.tournaments.start(MANAGER_A, open.id());

        assertThat(started.startedAt()).isEqualTo(NOW.plusSeconds(2 * 3600));
    }

    @Test
    void theMatchesGetTheirIdsFromTheGenerator() {
        Tournament open = world.openWithPlayers(4);

        Tournament started = world.tournaments.start(MANAGER_A, open.id());

        assertThat(started.bracket().matches()).extracting(match -> match.id().value().getMostSignificantBits())
                .containsOnly(7L);
        assertThat(started.bracket().matches()).extracting(match -> match.id()).doesNotHaveDuplicates();
    }

    @Test
    void startingWithTooFewRegistrationsIsAConflict() {
        Tournament open = world.openWithPlayers(1);
        int saves = world.repository.saves();

        assertThatThrownBy(() -> world.tournaments.start(MANAGER_A, open.id()))
                .isInstanceOf(TournamentConflictException.class);
        assertThat(world.repository.saves()).isEqualTo(saves);
        assertThat(world.reload(open.id()).status()).isEqualTo(TournamentStatus.REGISTRATION_OPEN);
    }

    @Test
    void aDraftCannotStart() {
        Tournament draft = world.draft();

        assertThatThrownBy(() -> world.tournaments.start(MANAGER_A, draft.id()))
                .isInstanceOf(TournamentConflictException.class);
    }

    @Test
    void startingTwiceChangesNothing() {
        Tournament open = world.openWithPlayers(4);
        Tournament started = world.tournaments.start(MANAGER_A, open.id());
        int saves = world.repository.saves();

        Tournament again = world.tournaments.start(MANAGER_A, open.id());

        assertThat(again).isEqualTo(started);
        assertThat(world.repository.saves()).isEqualTo(saves);
    }

    @Test
    void onlyAManagerOfTheOrganizationStarts() {
        Tournament open = world.openWithPlayers(2);

        assertThatThrownBy(() -> world.tournaments.start(MANAGER_B, open.id()))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> world.tournaments.start(playerCaller(1), open.id()))
                .isInstanceOf(ForbiddenException.class);
        assertThat(world.reload(open.id()).status()).isEqualTo(TournamentStatus.REGISTRATION_OPEN);
    }

    @Test
    void theDrawIsMadeWithTheRandomnessOfTheService() {
        assertThat(firstRoundOrder(new Random(1))).isEqualTo(firstRoundOrder(new Random(1)));
        assertThat(firstRoundOrder(new Random(1))).isNotEqualTo(firstRoundOrder(new Random(2)));
    }

    private List<ParticipantId> firstRoundOrder(Random random) {
        Harness other = new Harness();
        ManageTournamentService service = other.tournamentsWith(random);
        NewTournament request = new NewTournament(ORG_A, Set.of(VENUE), CHESS, "Cup", null, elimination(Seeding.RANDOM, false),
                ScoringPolicy.DEFAULT, 2, null, null, null);
        Tournament draft = service.create(MANAGER_A, request);
        service.publish(MANAGER_A, draft.id());
        for (int index = 1; index <= 8; index++) {
            other.registrations.register(playerCaller(index), draft.id(), new NewRegistration("P" + index, null));
        }
        Tournament started = service.start(MANAGER_A, draft.id());
        return started.bracket().matches().stream()
                .filter(match -> match.round() == 1)
                .sorted(Comparator.comparingInt(match -> match.slot()))
                .flatMap(match -> Stream.of(match.entrantOn(Side.RED), match.entrantOn(Side.BLUE)))
                .map(Entrant::id)
                .toList();
    }

    @Test
    void cancelsAPublishedTournament() {
        Tournament open = world.openWithPlayers(2);

        Tournament cancelled = world.tournaments.cancel(MANAGER_A, open.id());

        assertThat(cancelled.status()).isEqualTo(TournamentStatus.CANCELLED);
        assertThat(cancelled.registrations()).hasSize(2);
        assertThat(world.repository.findById(open.id())).contains(cancelled);
    }

    @Test
    void cancelsADraftToo() {
        Tournament draft = world.draft();

        assertThat(world.tournaments.cancel(MANAGER_A, draft.id()).status()).isEqualTo(TournamentStatus.CANCELLED);
    }

    @Test
    void cancellingTwiceChangesNothing() {
        Tournament open = world.open();
        Tournament cancelled = world.tournaments.cancel(MANAGER_A, open.id());
        int saves = world.repository.saves();

        Tournament again = world.tournaments.cancel(MANAGER_A, open.id());

        assertThat(again).isEqualTo(cancelled);
        assertThat(world.repository.saves()).isEqualTo(saves);
    }

    @Test
    void aCompletedTournamentCannotBeCancelled() {
        Tournament started = world.started(2);
        world.results.record(MANAGER_A, started.id(), world.readyMatch(started).id(),
                new ManualResult(Side.RED, 3, 1));

        assertThatThrownBy(() -> world.tournaments.cancel(MANAGER_A, started.id()))
                .isInstanceOf(TournamentConflictException.class);
    }

    @Test
    void onlyAManagerOfTheOrganizationCancels() {
        Tournament open = world.open();

        assertThatThrownBy(() -> world.tournaments.cancel(MANAGER_B, open.id()))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> world.tournaments.cancel(playerCaller(1), open.id()))
                .isInstanceOf(ForbiddenException.class);
        assertThat(world.reload(open.id())).isEqualTo(open);
    }

    @Test
    void everyTransitionLocksTheTournament() {
        Tournament open = world.openWithPlayers(2);
        int before = world.repository.lockedLoads().size();

        world.tournaments.publish(MANAGER_A, open.id());
        world.tournaments.start(MANAGER_A, open.id());
        world.tournaments.cancel(MANAGER_A, open.id());

        assertThat(world.repository.lockedLoads().subList(before, world.repository.lockedLoads().size()))
                .containsOnly(open.id())
                .hasSize(3);
    }
}
