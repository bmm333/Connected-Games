package com.connectedgames.tournament.application;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.tournament.application.port.in.Created;
import com.connectedgames.tournament.application.port.in.Idempotency;
import com.connectedgames.tournament.application.port.out.IdempotencyRecords.FirstCall;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentStatus;

import static com.connectedgames.tournament.application.AppFixtures.CHESS;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_A;
import static com.connectedgames.tournament.application.AppFixtures.NOBODY;
import static com.connectedgames.tournament.application.AppFixtures.ORG_A;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ManageTournamentServiceIdempotencyTest {

    private static final UUID KEY = new UUID(5, 1);
    private static final Idempotency ONE = new Idempotency("user-1", KEY, "request-a");

    private final Harness world = new Harness();

    private Created<Tournament> create(Idempotency idempotency) {
        return world.tournaments.create(MANAGER_A, world.request(ORG_A, CHESS), idempotency);
    }

    @Test
    void theFirstCallCreatesTheDraft() {
        Created<Tournament> created = create(ONE);

        assertThat(created.replayed()).isFalse();
        assertThat(created.value().status()).isEqualTo(TournamentStatus.DRAFT);
        assertThat(world.repository.findById(created.value().id())).contains(created.value());
        assertThat(world.repository.saves()).isEqualTo(1);
    }

    @Test
    void theKeyIsRememberedWithTheTournamentItCreated() {
        Created<Tournament> created = create(ONE);

        assertThat(world.idempotency.find("user-1", KEY))
                .contains(new FirstCall("request-a", created.value().id().value()));
    }

    @Test
    void theSameKeyReturnsTheFirstTournamentWithoutCreatingAnother() {
        Created<Tournament> first = create(ONE);

        Created<Tournament> second = create(ONE);

        assertThat(second.replayed()).isTrue();
        assertThat(second.value()).isEqualTo(first.value());
        assertThat(world.repository.saves()).isEqualTo(1);
        assertThat(world.idempotency.size()).isEqualTo(1);
    }

    @Test
    void aReplayShowsTheTournamentAsItIsNow() {
        Created<Tournament> first = create(ONE);
        world.tournaments.publish(MANAGER_A, first.value().id());

        Created<Tournament> second = create(ONE);

        assertThat(second.replayed()).isTrue();
        assertThat(second.value().status()).isEqualTo(TournamentStatus.REGISTRATION_OPEN);
    }

    @Test
    void aReplayDoesNotAskTheCatalogAgain() {
        create(ONE);
        int lookups = world.catalogLookups();
        int venueLookups = world.venueLookups();

        create(ONE);

        assertThat(lookups).isEqualTo(1);
        assertThat(venueLookups).isEqualTo(1);
        assertThat(world.catalogLookups()).isEqualTo(lookups);
        assertThat(world.venueLookups()).isEqualTo(venueLookups);
    }

    @Test
    void theSameKeyWithAnotherRequestIsRefusedAndCreatesNothing() {
        create(ONE);

        assertThatThrownBy(() -> create(new Idempotency("user-1", KEY, "request-b")))
                .isInstanceOf(IdempotencyKeyReusedException.class);

        assertThat(world.repository.saves()).isEqualTo(1);
    }

    @Test
    void theRefusalDoesNotChangeWhatTheKeyStands() {
        Created<Tournament> first = create(ONE);
        assertThatThrownBy(() -> create(new Idempotency("user-1", KEY, "request-b")))
                .isInstanceOf(IdempotencyKeyReusedException.class);

        Created<Tournament> again = create(ONE);

        assertThat(again.replayed()).isTrue();
        assertThat(again.value()).isEqualTo(first.value());
    }

    @Test
    void theKeyBelongsToTheCaller() {
        Created<Tournament> first = create(ONE);

        Created<Tournament> other = create(new Idempotency("user-2", KEY, "request-a"));

        assertThat(other.replayed()).isFalse();
        assertThat(other.value().id()).isNotEqualTo(first.value().id());
        assertThat(world.repository.saves()).isEqualTo(2);
    }

    @Test
    void anotherKeyCreatesAnotherTournament() {
        Created<Tournament> first = create(ONE);

        Created<Tournament> other = create(new Idempotency("user-1", new UUID(5, 2), "request-a"));

        assertThat(other.replayed()).isFalse();
        assertThat(other.value().id()).isNotEqualTo(first.value().id());
    }

    @Test
    void theKeyHoldsForTwentyFourHours() {
        Created<Tournament> first = create(ONE);
        world.clock.advance(Duration.ofHours(24));

        Created<Tournament> again = create(ONE);

        assertThat(again.replayed()).isTrue();
        assertThat(again.value()).isEqualTo(first.value());
    }

    @Test
    void afterTwentyFourHoursTheKeyIsFreeAgain() {
        Created<Tournament> first = create(ONE);
        world.clock.advance(Duration.ofHours(24).plusMillis(1));

        Created<Tournament> again = create(ONE);

        assertThat(again.replayed()).isFalse();
        assertThat(again.value().id()).isNotEqualTo(first.value().id());
        assertThat(world.repository.saves()).isEqualTo(2);
    }

    @Test
    void anExpiredKeyCanBeUsedWithAnotherRequest() {
        create(ONE);
        world.clock.advance(Duration.ofHours(25));

        Created<Tournament> again = create(new Idempotency("user-1", KEY, "request-b"));

        assertThat(again.replayed()).isFalse();
    }

    @Test
    void aCallerWhoIsNotAManagerIsRefusedBeforeTheKeyIsUsed() {
        assertThatThrownBy(() -> world.tournaments.create(NOBODY, world.request(ORG_A, CHESS), ONE))
                .isInstanceOf(ForbiddenException.class);

        assertThat(world.idempotency.size()).isZero();
        assertThat(world.catalogLookups()).isZero();
    }

    @Test
    void aReplayOfATournamentThatWasDeletedIsNotFound() {
        Created<Tournament> first = create(ONE);
        world.tournaments.delete(MANAGER_A, first.value().id());

        assertThatThrownBy(() -> create(ONE)).isInstanceOf(TournamentNotFoundException.class);
    }

    @Test
    void creatingWithoutAKeyDoesNotUseTheKeys() {
        world.tournaments.create(MANAGER_A, world.request(ORG_A, CHESS));

        assertThat(world.idempotency.size()).isZero();
    }
}
