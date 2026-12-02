package com.connectedgames.tournament.application;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.tournament.application.port.in.Caller;
import com.connectedgames.tournament.application.port.in.Created;
import com.connectedgames.tournament.application.port.in.Idempotency;
import com.connectedgames.tournament.application.port.in.NewRegistration;
import com.connectedgames.tournament.application.port.out.IdempotencyRecords.FirstCall;
import com.connectedgames.tournament.domain.registration.Member;
import com.connectedgames.tournament.domain.registration.Registration;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentConflictException;
import com.connectedgames.tournament.domain.tournament.UnknownRegistrationException;

import static com.connectedgames.tournament.application.AppFixtures.FOOSBALL;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_A;
import static com.connectedgames.tournament.application.AppFixtures.member;
import static com.connectedgames.tournament.application.AppFixtures.playerCaller;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ManageRegistrationsServiceIdempotencyTest {

    private static final UUID KEY = new UUID(5, 1);
    private static final Idempotency ONE = new Idempotency("user-1", KEY, "request-a");

    private final Harness world = new Harness();

    private Created<Registration> register(Caller caller, Tournament tournament, Idempotency idempotency,
                                           Member... members) {
        return world.registrations.register(caller, tournament.id(), new NewRegistration("Ann", List.of(members)),
                idempotency);
    }

    private int registered(Tournament tournament) {
        return world.reload(tournament.id()).registrations().size();
    }

    @Test
    void theFirstCallRegistersThePlayer() {
        Tournament open = world.open();

        Created<Registration> created = register(playerCaller(1), open, ONE);

        assertThat(created.replayed()).isFalse();
        assertThat(world.reload(open.id()).registrations()).containsExactly(created.value());
    }

    @Test
    void theKeyIsRememberedWithTheRegistrationItCreated() {
        Tournament open = world.open();

        Created<Registration> created = register(playerCaller(1), open, ONE);

        assertThat(world.idempotency.find("user-1", KEY))
                .contains(new FirstCall("request-a", created.value().id().value()));
    }

    @Test
    void theSameKeyReturnsTheFirstRegistrationInsteadOfAConflict() {
        Tournament open = world.open();
        Created<Registration> first = register(playerCaller(1), open, ONE);
        int saves = world.repository.saves();

        Created<Registration> second = register(playerCaller(1), open, ONE);

        assertThat(second.replayed()).isTrue();
        assertThat(second.value()).isEqualTo(first.value());
        assertThat(registered(open)).isEqualTo(1);
        assertThat(world.repository.saves()).isEqualTo(saves);
    }

    @Test
    void withoutAKeyThePlayerAlreadyRegisteredIsRefused() {
        Tournament open = world.open();
        register(playerCaller(1), open, ONE);

        assertThatThrownBy(() -> world.registrations.register(playerCaller(1), open.id(),
                new NewRegistration("Ann", null))).isInstanceOf(TournamentConflictException.class);
    }

    @Test
    void anotherKeyDoesNotHideThatThePlayerIsAlreadyRegistered() {
        Tournament open = world.open();
        register(playerCaller(1), open, ONE);

        assertThatThrownBy(() -> register(playerCaller(1), open, new Idempotency("user-1", new UUID(5, 2), "request-a")))
                .isInstanceOf(TournamentConflictException.class);
    }

    @Test
    void aSquadReplayKeepsTheParticipantOfTheFirstCall() {
        Tournament open = world.open(FOOSBALL);
        Created<Registration> first = register(MANAGER_A, open, ONE, member(1), member(2));

        Created<Registration> second = register(MANAGER_A, open, ONE, member(1), member(2));

        assertThat(second.replayed()).isTrue();
        assertThat(second.value().participantId()).isEqualTo(first.value().participantId());
        assertThat(second.value()).isEqualTo(first.value());
        assertThat(registered(open)).isEqualTo(1);
    }

    @Test
    void aReplayStillAnswersOnceTheTournamentHasStarted() {
        Tournament open = world.open();
        Created<Registration> first = register(playerCaller(1), open, ONE);
        world.registrations.register(playerCaller(2), open.id(), new NewRegistration("Bob", null));
        world.tournaments.start(MANAGER_A, open.id());

        Created<Registration> again = register(playerCaller(1), open, ONE);

        assertThat(again.replayed()).isTrue();
        assertThat(again.value()).isEqualTo(first.value());
    }

    @Test
    void theSameKeyWithAnotherRequestIsRefused() {
        Tournament open = world.open();
        register(playerCaller(1), open, ONE);

        assertThatThrownBy(() -> register(playerCaller(1), open, new Idempotency("user-1", KEY, "request-b")))
                .isInstanceOf(IdempotencyKeyReusedException.class);

        assertThat(registered(open)).isEqualTo(1);
    }

    @Test
    void theKeyBelongsToTheCaller() {
        Tournament open = world.open();
        Created<Registration> first = register(playerCaller(1), open, ONE);

        Created<Registration> other = register(playerCaller(2), open, new Idempotency("user-2", KEY, "request-a"));

        assertThat(other.replayed()).isFalse();
        assertThat(other.value().id()).isNotEqualTo(first.value().id());
        assertThat(registered(open)).isEqualTo(2);
    }

    @Test
    void aReplayOfAWithdrawnRegistrationIsNotFound() {
        Tournament open = world.open();
        Created<Registration> first = register(playerCaller(1), open, ONE);
        world.registrations.withdraw(playerCaller(1), open.id(), first.value().id());

        assertThatThrownBy(() -> register(playerCaller(1), open, ONE))
                .isInstanceOf(UnknownRegistrationException.class);
    }

    @Test
    void afterTwentyFourHoursTheKeyIsFreeAndTheConflictReturns() {
        Tournament open = world.open();
        register(playerCaller(1), open, ONE);
        world.clock.advance(Duration.ofHours(24).plusMillis(1));

        assertThatThrownBy(() -> register(playerCaller(1), open, ONE))
                .isInstanceOf(TournamentConflictException.class);
    }

    @Test
    void theKeyHoldsForTwentyFourHours() {
        Tournament open = world.open();
        Created<Registration> first = register(playerCaller(1), open, ONE);
        world.clock.advance(Duration.ofHours(24));

        Created<Registration> again = register(playerCaller(1), open, ONE);

        assertThat(again.replayed()).isTrue();
        assertThat(again.value()).isEqualTo(first.value());
    }

    @Test
    void aDraftOfAnotherOrganizationIsNotFoundBeforeTheKeyIsUsed() {
        Tournament draft = world.draft();

        assertThatThrownBy(() -> register(playerCaller(1), draft, ONE))
                .isInstanceOf(TournamentNotFoundException.class);

        assertThat(world.idempotency.size()).isZero();
    }

    @Test
    void registeringWithoutAKeyDoesNotUseTheKeys() {
        Tournament open = world.open();

        world.registrations.register(playerCaller(1), open.id(), new NewRegistration("Ann", null));

        assertThat(world.idempotency.size()).isZero();
    }

    @Test
    void theTournamentIsLockedWhileTheKeyIsChecked() {
        Tournament open = world.open();
        int locked = world.repository.lockedLoads().size();

        register(playerCaller(1), open, ONE);

        assertThat(world.repository.lockedLoads()).hasSize(locked + 1);
    }
}
