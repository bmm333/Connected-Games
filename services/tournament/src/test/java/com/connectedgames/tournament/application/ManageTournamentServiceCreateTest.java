package com.connectedgames.tournament.application;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.tournament.application.port.in.Caller;
import com.connectedgames.tournament.application.port.in.NewTournament;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.standing.ScoringPolicy;
import com.connectedgames.tournament.domain.standing.Tiebreaker;
import com.connectedgames.tournament.domain.tournament.ParticipantKind;
import com.connectedgames.tournament.domain.tournament.Seeding;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentDetails;
import com.connectedgames.tournament.domain.tournament.TournamentStatus;

import static com.connectedgames.tournament.application.AppFixtures.CHESS;
import static com.connectedgames.tournament.application.AppFixtures.FOOSBALL;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_A;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_B;
import static com.connectedgames.tournament.application.AppFixtures.NOBODY;
import static com.connectedgames.tournament.application.AppFixtures.NOW;
import static com.connectedgames.tournament.application.AppFixtures.ORG_A;
import static com.connectedgames.tournament.application.AppFixtures.ORG_B;
import static com.connectedgames.tournament.application.AppFixtures.UNKNOWN_GAME;
import static com.connectedgames.tournament.application.AppFixtures.VENUE;
import static com.connectedgames.tournament.application.AppFixtures.elimination;
import static com.connectedgames.tournament.application.AppFixtures.playerCaller;
import static com.connectedgames.tournament.application.Harness.FIVE_DAYS;
import static com.connectedgames.tournament.application.Harness.SEVEN_DAYS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ManageTournamentServiceCreateTest {

    private final Harness world = new Harness();

    @Test
    void createsADraftOfTheOrganization() {
        Tournament created = world.tournaments.create(MANAGER_A, world.request(ORG_A, CHESS));

        assertThat(created.status()).isEqualTo(TournamentStatus.DRAFT);
        assertThat(created.organizationId()).isEqualTo(ORG_A);
        assertThat(created.createdAt()).isEqualTo(NOW);
        assertThat(created.registrations()).isEmpty();
        assertThat(world.repository.findById(created.id())).contains(created);
    }

    @Test
    void keepsTheDetailsOfTheRequest() {
        Tournament created = world.tournaments.create(MANAGER_A, world.request(ORG_A, CHESS));

        assertThat(created.details()).isEqualTo(new TournamentDetails("Winter cup", "Fall classic", VENUE,
                NOW.plus(SEVEN_DAYS), NOW.plus(FIVE_DAYS), 2, 16));
    }

    @Test
    void keepsTheFormatAndTheScoringOfTheRequest() {
        ScoringPolicy scoring = new ScoringPolicy(BigDecimal.valueOf(2), BigDecimal.ONE, BigDecimal.ZERO,
                List.of(Tiebreaker.WINS));
        NewTournament request = new NewTournament(ORG_A, null, CHESS, "Cup", null,
                elimination(Seeding.RANDOM, true), scoring, 2, null, null, null);

        Tournament created = world.tournaments.create(MANAGER_A, request);

        assertThat(created.setup().format()).isEqualTo(elimination(Seeding.RANDOM, true));
        assertThat(created.setup().scoring()).isEqualTo(scoring);
        assertThat(created.setup().gameTypeId()).isEqualTo(CHESS);
    }

    @Test
    void keepsTheMinimumAndTheMaximumOfTheRequest() {
        NewTournament request = new NewTournament(ORG_A, null, CHESS, "Cup", null, elimination(Seeding.MANUAL, false),
                ScoringPolicy.DEFAULT, 3, 9, null, null);

        Tournament created = world.tournaments.create(MANAGER_A, request);

        assertThat(created.details().minParticipants()).isEqualTo(3);
        assertThat(created.details().maxParticipants()).isEqualTo(9);
    }

    @Test
    void theIdComesFromTheGenerator() {
        Tournament created = world.tournaments.create(MANAGER_A, world.request(ORG_A, CHESS));

        assertThat(created.id()).isEqualTo(new TournamentId(new UUID(7, 1)));
    }

    @Test
    void eachTournamentHasItsOwnId() {
        Tournament first = world.tournaments.create(MANAGER_A, world.request(ORG_A, CHESS));
        Tournament second = world.tournaments.create(MANAGER_A, world.request(ORG_A, CHESS));

        assertThat(first.id()).isNotEqualTo(second.id());
    }

    @Test
    void theCreationTimeIsTheTimeOfTheCall() {
        world.clock.advance(Duration.ofHours(3));

        Tournament created = world.tournaments.create(MANAGER_A, world.request(ORG_A, CHESS));

        assertThat(created.createdAt()).isEqualTo(NOW.plusSeconds(3 * 3600));
    }

    @Test
    void aGameWithOnePlayerPerSideIsAPlayerTournament() {
        Tournament created = world.tournaments.create(MANAGER_A, world.request(ORG_A, CHESS));

        assertThat(created.setup().squadSize()).isEqualTo(1);
        assertThat(created.setup().participantKind()).isEqualTo(ParticipantKind.PLAYER);
    }

    @Test
    void aGameOfTeamsIsASquadTournament() {
        Tournament created = world.tournaments.create(MANAGER_A, world.request(ORG_A, FOOSBALL));

        assertThat(created.setup().squadSize()).isEqualTo(2);
        assertThat(created.setup().participantKind()).isEqualTo(ParticipantKind.SQUAD);
    }

    @Test
    void aManagerOfSeveralOrganizationsCreatesForEachOfThem() {
        Caller both = new Caller(Set.of(ORG_A, ORG_B), null);

        assertThat(world.tournaments.create(both, world.request(ORG_A, CHESS)).organizationId()).isEqualTo(ORG_A);
        assertThat(world.tournaments.create(both, world.request(ORG_B, CHESS)).organizationId()).isEqualTo(ORG_B);
    }

    @Test
    void onlyAManagerOfTheOrganizationCreates() {
        assertThatThrownBy(() -> world.tournaments.create(MANAGER_B, world.request(ORG_A, CHESS)))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> world.tournaments.create(playerCaller(1), world.request(ORG_A, CHESS)))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> world.tournaments.create(NOBODY, world.request(ORG_A, CHESS)))
                .isInstanceOf(ForbiddenException.class);
        assertThat(world.repository.saves()).isZero();
    }

    @Test
    void theCatalogIsNotAskedForACallerThatCannotCreate() {
        assertThatThrownBy(() -> world.tournaments.create(MANAGER_B, world.request(ORG_A, CHESS)))
                .isInstanceOf(ForbiddenException.class);

        assertThat(world.catalogLookups()).isZero();
    }

    @Test
    void aGameThatDoesNotExistIsRefused() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> world.tournaments.create(MANAGER_A, world.request(ORG_A, UNKNOWN_GAME)))
                .withMessage("The game type does not exist");
        assertThat(world.repository.saves()).isZero();
    }

    @Test
    void invalidDetailsAreRefusedBeforeTheCatalogIsAsked() {
        NewTournament request = new NewTournament(ORG_A, null, CHESS, " ", null, elimination(Seeding.MANUAL, false),
                ScoringPolicy.DEFAULT, 2, null, null, null);

        assertThatIllegalArgumentException().isThrownBy(() -> world.tournaments.create(MANAGER_A, request))
                .withMessage("The name has from 1 to 120 characters");
        assertThat(world.catalogLookups()).isZero();
        assertThat(world.repository.saves()).isZero();
    }
}
