package com.connectedgames.tournament.application;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.tournament.application.port.in.Caller;
import com.connectedgames.tournament.application.port.in.Change;
import com.connectedgames.tournament.application.port.in.NewRegistration;
import com.connectedgames.tournament.domain.ParticipantId;
import com.connectedgames.tournament.domain.RegistrationId;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.registration.Member;
import com.connectedgames.tournament.domain.registration.Registration;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentConflictException;
import com.connectedgames.tournament.domain.tournament.UnknownRegistrationException;

import static com.connectedgames.tournament.application.AppFixtures.CHESS;
import static com.connectedgames.tournament.application.AppFixtures.FOOSBALL;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_A;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_B;
import static com.connectedgames.tournament.application.AppFixtures.NOBODY;
import static com.connectedgames.tournament.application.AppFixtures.NOW;
import static com.connectedgames.tournament.application.AppFixtures.ORG_B;
import static com.connectedgames.tournament.application.AppFixtures.VENUE_B;
import static com.connectedgames.tournament.application.AppFixtures.member;
import static com.connectedgames.tournament.application.AppFixtures.participant;
import static com.connectedgames.tournament.application.AppFixtures.player;
import static com.connectedgames.tournament.application.AppFixtures.playerCaller;
import static com.connectedgames.tournament.application.ChangesBuilder.changes;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ManageRegistrationsServiceTest {

    private final Harness world = new Harness();

    private Registration register(Caller caller, Tournament tournament, String name, Member... members) {
        return world.registrations.register(caller, tournament.id(), new NewRegistration(name, List.of(members)));
    }

    @Test
    void aPlayerRegistersItself() {
        Tournament open = world.open();

        Registration registration = register(playerCaller(1), open, "Ann");

        assertThat(registration.participantId()).isEqualTo(participant(1));
        assertThat(registration.displayName()).isEqualTo("Ann");
        assertThat(registration.members()).containsExactly(new Member(player(1), "Ann"));
        assertThat(registration.seed()).isNull();
        assertThat(registration.registeredAt()).isEqualTo(NOW);
        assertThat(world.reload(open.id()).registrations()).containsExactly(registration);
    }

    @Test
    void theRegistrationIdComesFromTheGenerator() {
        Tournament open = world.open();

        Registration registration = register(playerCaller(1), open, "Ann");

        assertThat(registration.id()).isEqualTo(new RegistrationId(new UUID(7, 2)));
    }

    @Test
    void theRegistrationTimeIsTheTimeOfTheCall() {
        Tournament open = world.open();
        world.clock.advance(Duration.ofHours(1));

        Registration registration = register(playerCaller(1), open, "Ann");

        assertThat(registration.registeredAt()).isEqualTo(NOW.plusSeconds(3600));
    }

    @Test
    void aManagerRegistersAPlayerAtTheDesk() {
        Tournament open = world.open();

        Registration registration = register(MANAGER_A, open, "Bob", member(5));

        assertThat(registration.participantId()).isEqualTo(participant(5));
        assertThat(registration.members()).containsExactly(member(5));
        assertThat(registration.displayName()).isEqualTo("Bob");
    }

    @Test
    void aPlayerCanSendItselfAsTheMember() {
        Tournament open = world.open();

        Registration registration = register(playerCaller(1), open, "Ann", member(1));

        assertThat(registration.participantId()).isEqualTo(participant(1));
    }

    @Test
    void aPlayerCannotRegisterSomeoneElse() {
        Tournament open = world.open();
        int saves = world.repository.saves();

        assertThatThrownBy(() -> register(playerCaller(1), open, "Bob", member(2)))
                .isInstanceOf(ForbiddenException.class);
        assertThat(world.repository.saves()).isEqualTo(saves);
    }

    @Test
    void aManagerOfAnotherOrganizationCannotRegisterOthers() {
        Tournament open = world.open();

        assertThatThrownBy(() -> register(MANAGER_B, open, "Bob", member(2)))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void aManagerOfAnotherOrganizationRegistersItselfAsAPlayer() {
        Tournament open = world.open();
        Caller managerAndPlayer = new Caller(Map.of(VENUE_B, ORG_B), false, player(7));

        Registration registration = world.registrations.register(managerAndPlayer, open.id(),
                new NewRegistration("Eve", null));

        assertThat(registration.participantId()).isEqualTo(participant(7));
    }

    @Test
    void aCallerWithoutPlayerCannotRegisterItself() {
        Tournament open = world.open();

        assertThatIllegalArgumentException()
                .isThrownBy(() -> world.registrations.register(NOBODY, open.id(), new NewRegistration("X", null)))
                .withMessage("The player to register is missing");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> world.registrations.register(MANAGER_A, open.id(), new NewRegistration("X", null)))
                .withMessage("The player to register is missing");
    }

    @Test
    void aSquadRegistersWithItsMembers() {
        Tournament open = world.open(FOOSBALL);

        Registration registration = register(playerCaller(1), open, "Reds", member(1), member(2));

        assertThat(registration.members()).containsExactly(member(1), member(2));
        assertThat(registration.displayName()).isEqualTo("Reds");
        assertThat(world.reload(open.id()).registrations()).containsExactly(registration);
    }

    @Test
    void theParticipantOfASquadIsGenerated() {
        Tournament open = world.open(FOOSBALL);

        Registration registration = register(playerCaller(1), open, "Reds", member(1), member(2));

        assertThat(registration.participantId()).isEqualTo(new ParticipantId(new UUID(7, 3).toString()));
        assertThat(registration.id()).isEqualTo(new RegistrationId(new UUID(7, 2)));
    }

    @Test
    void aSquadWithoutMembersIsRefused() {
        Tournament open = world.open(FOOSBALL);

        assertThatIllegalArgumentException()
                .isThrownBy(() -> world.registrations.register(playerCaller(1), open.id(),
                        new NewRegistration("Reds", null)))
                .withMessage("A squad needs its members");
    }

    @Test
    void aSquadWithTheWrongNumberOfPlayersIsRefused() {
        Tournament open = world.open(FOOSBALL);

        assertThatIllegalArgumentException().isThrownBy(() -> register(playerCaller(1), open, "Reds", member(1)))
                .withMessage("A registration has 2 players");
    }

    @Test
    void aPlayerOutsideTheSquadCannotRegisterIt() {
        Tournament open = world.open(FOOSBALL);

        assertThatThrownBy(() -> register(playerCaller(9), open, "Reds", member(1), member(2)))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void aManagerRegistersAnySquad() {
        Tournament open = world.open(FOOSBALL);

        Registration registration = register(MANAGER_A, open, "Reds", member(1), member(2));

        assertThat(registration.members()).containsExactly(member(1), member(2));
    }

    @Test
    void aPlayerRegistersOnlyOnce() {
        Tournament open = world.open();
        register(playerCaller(1), open, "Ann");
        int saves = world.repository.saves();

        assertThatThrownBy(() -> register(playerCaller(1), open, "Ann"))
                .isInstanceOf(TournamentConflictException.class).hasMessage("The participant is already registered");
        assertThat(world.repository.saves()).isEqualTo(saves);
    }

    @Test
    void aPlayerCannotBeInTwoSquads() {
        Tournament open = world.open(FOOSBALL);
        register(MANAGER_A, open, "Reds", member(1), member(2));

        assertThatThrownBy(() -> register(MANAGER_A, open, "Blues", member(2), member(3)))
                .isInstanceOf(TournamentConflictException.class).hasMessage("A player is already registered");
    }

    @Test
    void playersRegisterInTheTournamentsOfAnyOrganization() {
        Tournament open = world.open();

        Registration registration = register(new Caller(Map.of(VENUE_B, ORG_B), false, player(3)), open, "Cy");

        assertThat(registration.participantId()).isEqualTo(participant(3));
    }

    @Test
    void theRegistrationsCloseAtTheDeadline() {
        Tournament open = world.open();
        world.clock.advance(Harness.FIVE_DAYS.plusSeconds(1));

        assertThatThrownBy(() -> register(playerCaller(1), open, "Ann"))
                .isInstanceOf(TournamentConflictException.class).hasMessage("The registrations are closed");
    }

    @Test
    void theLastInstantStillCounts() {
        Tournament open = world.open();
        world.clock.advance(Harness.FIVE_DAYS);

        assertThat(register(playerCaller(1), open, "Ann").participantId()).isEqualTo(participant(1));
    }

    @Test
    void aFullTournamentRefusesNewRegistrations() {
        Tournament draft = world.draft();
        world.tournaments.update(MANAGER_A, draft.id(), changes().max(Change.to(2)).build());
        world.tournaments.publish(MANAGER_A, draft.id());
        register(playerCaller(1), draft, "A");
        register(playerCaller(2), draft, "B");

        assertThatThrownBy(() -> register(playerCaller(3), draft, "C"))
                .isInstanceOf(TournamentConflictException.class).hasMessage("The tournament is full");
    }

    @Test
    void aDraftHasNoRegistrationsForTheManager() {
        Tournament draft = world.draft();

        assertThatThrownBy(() -> register(MANAGER_A, draft, "Bob", member(5)))
                .isInstanceOf(TournamentConflictException.class).hasMessage("The registrations are not open");
    }

    @Test
    void aDraftDoesNotExistForAPlayer() {
        Tournament draft = world.draft();

        assertThatThrownBy(() -> register(playerCaller(1), draft, "Ann"))
                .isInstanceOf(TournamentNotFoundException.class);
    }

    @Test
    void aStartedTournamentRefusesNewRegistrations() {
        Tournament started = world.started(2);

        assertThatThrownBy(() -> register(playerCaller(5), started, "Eve"))
                .isInstanceOf(TournamentConflictException.class);
    }

    @Test
    void aTournamentThatDoesNotExistIsNotFound() {
        assertThatThrownBy(() -> world.registrations.register(playerCaller(1), new TournamentId(new UUID(9, 9)),
                new NewRegistration("Ann", null))).isInstanceOf(TournamentNotFoundException.class);
    }

    @Test
    void registeringLocksTheTournament() {
        Tournament open = world.open();
        int before = world.repository.lockedLoads().size();

        register(playerCaller(1), open, "Ann");

        assertThat(world.repository.lockedLoads()).hasSize(before + 1).endsWith(open.id());
    }

    @Test
    void aManagerSetsTheSeed() {
        Tournament open = world.openWithPlayers(2);
        Registration first = open.registrations().get(0);

        Registration seeded = world.registrations.seed(MANAGER_A, open.id(), first.id(), 1);

        assertThat(seeded.seed()).isEqualTo(1);
        assertThat(seeded.id()).isEqualTo(first.id());
        assertThat(world.reload(open.id()).registration(first.id()).orElseThrow().seed()).isEqualTo(1);
    }

    @Test
    void aSeedCanBeRemoved() {
        Tournament open = world.openWithPlayers(2);
        Registration first = open.registrations().get(0);
        world.registrations.seed(MANAGER_A, open.id(), first.id(), 1);

        Registration cleared = world.registrations.seed(MANAGER_A, open.id(), first.id(), null);

        assertThat(cleared.seed()).isNull();
        assertThat(world.reload(open.id()).registration(first.id()).orElseThrow().seed()).isNull();
    }

    @Test
    void twoRegistrationsCannotHaveTheSameSeed() {
        Tournament open = world.openWithPlayers(2);
        world.registrations.seed(MANAGER_A, open.id(), open.registrations().get(0).id(), 1);

        assertThatThrownBy(() -> world.registrations.seed(MANAGER_A, open.id(), open.registrations().get(1).id(), 1))
                .isInstanceOf(TournamentConflictException.class).hasMessage("The seed is already taken");
    }

    @Test
    void theSameSeedAgainChangesNothing() {
        Tournament open = world.openWithPlayers(2);
        Registration first = open.registrations().get(0);
        world.registrations.seed(MANAGER_A, open.id(), first.id(), 1);
        int saves = world.repository.saves();

        Registration again = world.registrations.seed(MANAGER_A, open.id(), first.id(), 1);

        assertThat(again.seed()).isEqualTo(1);
        assertThat(world.repository.saves()).isEqualTo(saves);
    }

    @Test
    void aRegistrationThatDoesNotExistHasNoSeed() {
        Tournament open = world.openWithPlayers(2);

        assertThatThrownBy(() -> world.registrations.seed(MANAGER_A, open.id(), new RegistrationId(new UUID(9, 9)), 1))
                .isInstanceOf(UnknownRegistrationException.class);
    }

    @Test
    void onlyAManagerOfTheOrganizationSeeds() {
        Tournament open = world.openWithPlayers(2);
        RegistrationId first = open.registrations().get(0).id();

        assertThatThrownBy(() -> world.registrations.seed(playerCaller(1), open.id(), first, 1))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> world.registrations.seed(MANAGER_B, open.id(), first, 1))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void theSeedCannotChangeOnceTheTournamentHasStarted() {
        Tournament started = world.started(2);

        assertThatThrownBy(() -> world.registrations.seed(MANAGER_A, started.id(),
                started.registrations().get(0).id(), 1)).isInstanceOf(TournamentConflictException.class);
    }

    @Test
    void aPlayerWithdrawsItsOwnRegistration() {
        Tournament open = world.openWithPlayers(3);
        RegistrationId second = open.registrations().get(1).id();

        world.registrations.withdraw(playerCaller(2), open.id(), second);

        assertThat(world.reload(open.id()).registrations()).extracting(Registration::id)
                .containsExactly(open.registrations().get(0).id(), open.registrations().get(2).id());
    }

    @Test
    void aPlayerOfASquadWithdrawsTheSquad() {
        Tournament open = world.open(FOOSBALL);
        Registration squad = register(MANAGER_A, open, "Reds", member(1), member(2));

        world.registrations.withdraw(playerCaller(2), open.id(), squad.id());

        assertThat(world.reload(open.id()).registrations()).isEmpty();
    }

    @Test
    void aManagerWithdrawsAnyRegistration() {
        Tournament open = world.openWithPlayers(2);

        world.registrations.withdraw(MANAGER_A, open.id(), open.registrations().get(0).id());

        assertThat(world.reload(open.id()).registrations()).hasSize(1);
    }

    @Test
    void aPlayerCannotWithdrawTheRegistrationOfSomeoneElse() {
        Tournament open = world.openWithPlayers(2);
        int saves = world.repository.saves();

        assertThatThrownBy(() -> world.registrations.withdraw(playerCaller(1), open.id(),
                open.registrations().get(1).id())).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> world.registrations.withdraw(MANAGER_B, open.id(),
                open.registrations().get(1).id())).isInstanceOf(ForbiddenException.class);
        assertThat(world.repository.saves()).isEqualTo(saves);
    }

    @Test
    void aRegistrationThatDoesNotExistIsNotFoundForAnyone() {
        Tournament open = world.openWithPlayers(2);
        RegistrationId missing = new RegistrationId(new UUID(9, 9));

        assertThatThrownBy(() -> world.registrations.withdraw(playerCaller(1), open.id(), missing))
                .isInstanceOf(UnknownRegistrationException.class);
        assertThatThrownBy(() -> world.registrations.withdraw(MANAGER_A, open.id(), missing))
                .isInstanceOf(UnknownRegistrationException.class);
    }

    @Test
    void nobodyLeavesOnceTheTournamentHasStarted() {
        Tournament started = world.started(2);

        assertThatThrownBy(() -> world.registrations.withdraw(playerCaller(1), started.id(),
                started.registrations().get(0).id())).isInstanceOf(TournamentConflictException.class);
        assertThatThrownBy(() -> world.registrations.withdraw(MANAGER_A, started.id(),
                started.registrations().get(0).id())).isInstanceOf(TournamentConflictException.class);
    }

    @Test
    void withdrawingFromAnUnknownTournamentIsNotFound() {
        assertThatThrownBy(() -> world.registrations.withdraw(playerCaller(1), new TournamentId(new UUID(9, 9)),
                new RegistrationId(new UUID(9, 8)))).isInstanceOf(TournamentNotFoundException.class);
    }

    @Test
    void withdrawingLocksTheTournament() {
        Tournament open = world.openWithPlayers(2);
        int before = world.repository.lockedLoads().size();

        world.registrations.withdraw(playerCaller(1), open.id(), open.registrations().get(0).id());

        assertThat(world.repository.lockedLoads()).hasSize(before + 1);
    }

    @Test
    void seedingLocksTheTournament() {
        Tournament open = world.openWithPlayers(2);
        int before = world.repository.lockedLoads().size();

        world.registrations.seed(MANAGER_A, open.id(), open.registrations().get(0).id(), 1);

        assertThat(world.repository.lockedLoads()).hasSize(before + 1);
    }

    @Test
    void aChessTournamentIsAPlayerTournament() {
        Tournament open = world.open(CHESS);

        assertThat(register(playerCaller(1), open, "Ann").members()).hasSize(1);
    }
}
