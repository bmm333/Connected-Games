package com.connectedgames.tournament.application;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.tournament.application.port.in.Change;
import com.connectedgames.tournament.application.port.in.TournamentChanges;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.standing.ScoringPolicy;
import com.connectedgames.tournament.domain.standing.Tiebreaker;
import com.connectedgames.tournament.domain.tournament.ParticipantKind;
import com.connectedgames.tournament.domain.tournament.Seeding;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentConflictException;
import com.connectedgames.tournament.domain.tournament.TournamentDetails;
import com.connectedgames.tournament.domain.tournament.TournamentStatus;

import static com.connectedgames.tournament.application.AppFixtures.CHESS;
import static com.connectedgames.tournament.application.AppFixtures.FOOSBALL;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_A;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_B;
import static com.connectedgames.tournament.application.AppFixtures.NOBODY;
import static com.connectedgames.tournament.application.AppFixtures.NOW;
import static com.connectedgames.tournament.application.AppFixtures.UNKNOWN_GAME;
import static com.connectedgames.tournament.application.AppFixtures.VENUE;
import static com.connectedgames.tournament.application.AppFixtures.elimination;
import static com.connectedgames.tournament.application.AppFixtures.playerCaller;
import static com.connectedgames.tournament.application.ChangesBuilder.changes;
import static com.connectedgames.tournament.application.Harness.FIVE_DAYS;
import static com.connectedgames.tournament.application.Harness.SEVEN_DAYS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ManageTournamentServiceUpdateTest {

    private static final VenueId OTHER_VENUE = new VenueId(new UUID(12, 2));

    private final Harness world = new Harness();

    @Test
    void changesTheFieldsThatAreSent() {
        Tournament draft = world.draft();

        Tournament updated = world.tournaments.update(MANAGER_A, draft.id(),
                changes().name("Spring cup").min(4).build());

        assertThat(updated.details().name()).isEqualTo("Spring cup");
        assertThat(updated.details().minParticipants()).isEqualTo(4);
        assertThat(world.repository.findById(draft.id())).contains(updated);
    }

    @Test
    void keepsTheFieldsThatAreNotSent() {
        Tournament draft = world.draft();

        Tournament updated = world.tournaments.update(MANAGER_A, draft.id(), changes().name("Spring cup").build());

        assertThat(updated.details()).isEqualTo(new TournamentDetails("Spring cup", "Fall classic", VENUE,
                NOW.plus(SEVEN_DAYS), NOW.plus(FIVE_DAYS), 2, 16));
        assertThat(updated.setup()).isEqualTo(draft.setup());
    }

    @Test
    void setsTheFieldsThatCanBeCleared() {
        Tournament draft = world.draft();
        Instant startsAt = NOW.plus(Duration.ofDays(30));
        Instant closesAt = NOW.plus(Duration.ofDays(20));

        Tournament updated = world.tournaments.update(MANAGER_A, draft.id(), changes()
                .venue(Change.to(OTHER_VENUE)).description(Change.to("Spring classic")).max(Change.to(8))
                .startsAt(Change.to(startsAt)).registrationClosesAt(Change.to(closesAt)).build());

        assertThat(updated.details()).isEqualTo(
                new TournamentDetails("Winter cup", "Spring classic", OTHER_VENUE, startsAt, closesAt, 2, 8));
    }

    @Test
    void clearsTheFieldsThatCanBeCleared() {
        Tournament draft = world.draft();

        Tournament updated = world.tournaments.update(MANAGER_A, draft.id(), changes()
                .venue(Change.clear()).description(Change.clear()).max(Change.clear())
                .startsAt(Change.clear()).registrationClosesAt(Change.clear()).build());

        assertThat(updated.details()).isEqualTo(new TournamentDetails("Winter cup", null, null, null, null, 2, null));
    }

    @Test
    void changingTheGameTakesTheSquadSizeFromTheCatalog() {
        Tournament draft = world.draft(CHESS);

        Tournament updated = world.tournaments.update(MANAGER_A, draft.id(), changes().gameType(FOOSBALL).build());

        assertThat(updated.setup().gameTypeId()).isEqualTo(FOOSBALL);
        assertThat(updated.setup().squadSize()).isEqualTo(2);
        assertThat(updated.setup().participantKind()).isEqualTo(ParticipantKind.SQUAD);
    }

    @Test
    void theSameGameDoesNotAskTheCatalogAgain() {
        Tournament draft = world.draft(CHESS);
        int lookups = world.catalogLookups();

        world.tournaments.update(MANAGER_A, draft.id(), changes().gameType(CHESS).name("Spring cup").build());

        assertThat(world.catalogLookups()).isEqualTo(lookups);
    }

    @Test
    void aGameThatDoesNotExistIsRefused() {
        Tournament draft = world.draft();
        int saves = world.repository.saves();

        assertThatIllegalArgumentException()
                .isThrownBy(() -> world.tournaments.update(MANAGER_A, draft.id(),
                        changes().gameType(UNKNOWN_GAME).build()))
                .withMessage("The game type does not exist");
        assertThat(world.repository.saves()).isEqualTo(saves);
    }

    @Test
    void theFormatAndTheScoringChangeInADraft() {
        Tournament draft = world.draft();
        ScoringPolicy scoring = new ScoringPolicy(BigDecimal.valueOf(5), BigDecimal.ONE, BigDecimal.ZERO,
                List.of(Tiebreaker.WINS));

        Tournament updated = world.tournaments.update(MANAGER_A, draft.id(),
                changes().format(elimination(Seeding.RANDOM, true)).scoring(scoring).build());

        assertThat(updated.setup().format()).isEqualTo(elimination(Seeding.RANDOM, true));
        assertThat(updated.setup().scoring()).isEqualTo(scoring);
        assertThat(updated.setup().gameTypeId()).isEqualTo(CHESS);
        assertThat(updated.setup().squadSize()).isEqualTo(1);
    }

    @Test
    void theFormatCannotChangeOnceTheTournamentIsPublished() {
        Tournament open = world.open();
        int saves = world.repository.saves();

        assertThatThrownBy(() -> world.tournaments.update(MANAGER_A, open.id(),
                changes().format(elimination(Seeding.RANDOM, true)).build()))
                .isInstanceOf(TournamentConflictException.class);
        assertThat(world.repository.saves()).isEqualTo(saves);
        assertThat(world.reload(open.id())).isEqualTo(open);
    }

    @Test
    void theScoringCannotChangeOnceTheTournamentIsPublished() {
        Tournament open = world.open();
        ScoringPolicy scoring = new ScoringPolicy(BigDecimal.TEN, BigDecimal.ONE, BigDecimal.ZERO, List.of());

        assertThatThrownBy(() -> world.tournaments.update(MANAGER_A, open.id(), changes().scoring(scoring).build()))
                .isInstanceOf(TournamentConflictException.class);
    }

    @Test
    void theGameCannotChangeOnceTheTournamentIsPublished() {
        Tournament open = world.open(CHESS);

        assertThatThrownBy(() -> world.tournaments.update(MANAGER_A, open.id(),
                changes().gameType(FOOSBALL).build())).isInstanceOf(TournamentConflictException.class);
    }

    @Test
    void sendingTheCurrentFormatAgainIsNotAChange() {
        Tournament open = world.open();
        int saves = world.repository.saves();

        Tournament updated = world.tournaments.update(MANAGER_A, open.id(),
                changes().format(open.setup().format()).gameType(CHESS).scoring(ScoringPolicy.DEFAULT).build());

        assertThat(updated).isEqualTo(open);
        assertThat(world.repository.saves()).isEqualTo(saves);
    }

    @Test
    void theDetailsChangeWhileTheTournamentIsOpen() {
        Tournament open = world.open();

        Tournament updated = world.tournaments.update(MANAGER_A, open.id(), changes().name("Spring cup").build());

        assertThat(updated.status()).isEqualTo(TournamentStatus.REGISTRATION_OPEN);
        assertThat(updated.details().name()).isEqualTo("Spring cup");
    }

    @Test
    void theDetailsCannotChangeOnceTheTournamentHasStarted() {
        Tournament started = world.started(2);

        assertThatThrownBy(() -> world.tournaments.update(MANAGER_A, started.id(),
                changes().name("Spring cup").build())).isInstanceOf(TournamentConflictException.class);
    }

    @Test
    void sendingNothingChangesNothing() {
        Tournament draft = world.draft();
        int saves = world.repository.saves();

        Tournament updated = world.tournaments.update(MANAGER_A, draft.id(), TournamentChanges.none());

        assertThat(updated).isEqualTo(draft);
        assertThat(world.repository.saves()).isEqualTo(saves);
    }

    @Test
    void aStartedTournamentAcceptsAnUpdateThatChangesNothing() {
        Tournament started = world.started(2);
        int saves = world.repository.saves();

        Tournament updated = world.tournaments.update(MANAGER_A, started.id(),
                changes().name(started.details().name()).build());

        assertThat(updated).isEqualTo(started);
        assertThat(world.repository.saves()).isEqualTo(saves);
    }

    @Test
    void theMaximumCannotBeBelowTheRegistrations() {
        Tournament open = world.openWithPlayers(3);

        assertThatThrownBy(() -> world.tournaments.update(MANAGER_A, open.id(), changes().max(Change.to(2)).build()))
                .isInstanceOf(TournamentConflictException.class)
                .hasMessage("There are already more registrations than the maximum");
    }

    @Test
    void anInvalidResultIsRefusedAndNothingIsSaved() {
        Tournament draft = world.draft();
        int saves = world.repository.saves();

        assertThatIllegalArgumentException()
                .isThrownBy(() -> world.tournaments.update(MANAGER_A, draft.id(), changes().max(Change.to(1)).build()))
                .withMessage("The maximum cannot be lower than the minimum");
        assertThat(world.repository.saves()).isEqualTo(saves);
    }

    @Test
    void onlyAManagerOfTheOrganizationChanges() {
        Tournament open = world.open();

        assertThatThrownBy(() -> world.tournaments.update(MANAGER_B, open.id(), changes().name("x").build()))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> world.tournaments.update(playerCaller(1), open.id(), changes().name("x").build()))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> world.tournaments.update(NOBODY, open.id(), changes().name("x").build()))
                .isInstanceOf(ForbiddenException.class);
        assertThat(world.reload(open.id())).isEqualTo(open);
    }

    @Test
    void aDraftOfAnotherOrganizationDoesNotExist() {
        Tournament draft = world.draft();

        assertThatThrownBy(() -> world.tournaments.update(MANAGER_B, draft.id(), changes().name("x").build()))
                .isInstanceOf(TournamentNotFoundException.class);
        assertThatThrownBy(() -> world.tournaments.update(playerCaller(1), draft.id(), changes().name("x").build()))
                .isInstanceOf(TournamentNotFoundException.class);
    }

    @Test
    void aTournamentThatDoesNotExistIsNotFound() {
        assertThatThrownBy(() -> world.tournaments.update(MANAGER_A, new TournamentId(new UUID(9, 9)),
                changes().name("x").build())).isInstanceOf(TournamentNotFoundException.class);
    }

    @Test
    void theTournamentIsLockedWhileItChanges() {
        Tournament draft = world.draft();

        world.tournaments.update(MANAGER_A, draft.id(), changes().name("Spring cup").build());

        assertThat(world.repository.lockedLoads()).contains(draft.id());
    }
}
