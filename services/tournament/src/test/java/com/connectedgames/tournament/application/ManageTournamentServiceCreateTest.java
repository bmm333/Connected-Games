package com.connectedgames.tournament.application;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.tournament.application.port.in.Caller;
import com.connectedgames.tournament.application.port.in.NewTournament;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.standing.ScoringPolicy;
import com.connectedgames.tournament.domain.standing.Tiebreaker;
import com.connectedgames.tournament.domain.tournament.ParticipantKind;
import com.connectedgames.tournament.domain.tournament.Seeding;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentDetails;
import com.connectedgames.tournament.domain.tournament.TournamentStatus;

import static com.connectedgames.tournament.application.AppFixtures.ADMIN;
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
import static com.connectedgames.tournament.application.AppFixtures.VENUE_A2;
import static com.connectedgames.tournament.application.AppFixtures.VENUE_B;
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

        assertThat(created.details()).isEqualTo(new TournamentDetails("Winter cup", "Fall classic", Set.of(VENUE),
                NOW.plus(SEVEN_DAYS), NOW.plus(FIVE_DAYS), 2, 16));
    }

    @Test
    void keepsTheFormatAndTheScoringOfTheRequest() {
        ScoringPolicy scoring = new ScoringPolicy(BigDecimal.valueOf(2), BigDecimal.ONE, BigDecimal.ZERO,
                List.of(Tiebreaker.WINS));
        NewTournament request = new NewTournament(ORG_A, Set.of(VENUE), CHESS, "Cup", null,
                elimination(Seeding.RANDOM, true), scoring, 2, null, null, null);

        Tournament created = world.tournaments.create(MANAGER_A, request);

        assertThat(created.setup().format()).isEqualTo(elimination(Seeding.RANDOM, true));
        assertThat(created.setup().scoring()).isEqualTo(scoring);
        assertThat(created.setup().gameTypeId()).isEqualTo(CHESS);
    }

    @Test
    void keepsTheMinimumAndTheMaximumOfTheRequest() {
        NewTournament request = new NewTournament(ORG_A, Set.of(VENUE), CHESS, "Cup", null, elimination(Seeding.MANUAL, false),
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
        Caller both = new Caller(Map.of(VENUE, ORG_A, VENUE_B, ORG_B), false, null);

        assertThat(world.tournaments.create(both, world.request(ORG_A, CHESS)).organizationId()).isEqualTo(ORG_A);
        assertThat(world.tournaments.create(both, world.request(ORG_B, CHESS)).organizationId()).isEqualTo(ORG_B);
    }

    @Test
    void aManagerOfEveryVenueCreatesATournamentOverAllOfThem() {
        Caller both = new Caller(Map.of(VENUE, ORG_A, VENUE_A2, ORG_A), false, null);

        Tournament created = world.tournaments.create(both, world.request(ORG_A, Set.of(VENUE, VENUE_A2), CHESS));

        assertThat(created.details().venueIds()).containsExactlyInAnyOrder(VENUE, VENUE_A2);
        assertThat(world.venueLookups()).isEqualTo(2);
    }

    @Test
    void aManagerOfOnlySomeOfTheVenuesCannotCreate() {
        assertThatThrownBy(() -> world.tournaments.create(MANAGER_A,
                world.request(ORG_A, Set.of(VENUE, VENUE_A2), CHESS)))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("Only a manager of every venue of the tournament can choose them");
        assertThat(world.venueLookups()).isZero();
        assertThat(world.repository.saves()).isZero();
    }

    @Test
    void aRoleOfAnotherOrganizationDoesNotChooseTheVenue() {
        Caller wrongOrganization = new Caller(Map.of(VENUE, ORG_B), false, null);

        assertThatThrownBy(() -> world.tournaments.create(wrongOrganization, world.request(ORG_A, CHESS)))
                .isInstanceOf(ForbiddenException.class);
        assertThat(world.venueLookups()).isZero();
    }

    @Test
    void thePlatformAdminCreatesOverAnyVenueOfTheOrganization() {
        Tournament created = world.tournaments.create(ADMIN, world.request(ORG_A, Set.of(VENUE, VENUE_A2), CHESS));

        assertThat(created.details().venueIds()).containsExactlyInAnyOrder(VENUE, VENUE_A2);
    }

    @Test
    void aTournamentNeedsAtLeastOneVenue() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> world.tournaments.create(ADMIN, world.request(ORG_A, Set.of(), CHESS)))
                .withMessage("A tournament has at least one venue");
        assertThat(world.repository.saves()).isZero();
    }

    @Test
    void aVenueOfAnotherOrganizationIsRefused() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> world.tournaments.create(ADMIN, world.request(ORG_A, Set.of(VENUE, VENUE_B), CHESS)))
                .withMessageContaining("is not of the organization");
        assertThat(world.repository.saves()).isZero();
    }

    @Test
    void aVenueThatDoesNotExistIsRefused() {
        VenueId unknown = new VenueId(new UUID(12, 99));

        assertThatIllegalArgumentException()
                .isThrownBy(() -> world.tournaments.create(ADMIN, world.request(ORG_A, Set.of(unknown), CHESS)))
                .withMessageContaining("does not exist");
        assertThat(world.repository.saves()).isZero();
    }

    @Test
    void moreThanTwentyVenuesAreRefusedBeforeTheCatalogIsAsked() {
        Set<VenueId> many = new HashSet<>();
        for (int index = 0; index < 21; index++) {
            many.add(new VenueId(new UUID(13, index)));
        }

        assertThatIllegalArgumentException()
                .isThrownBy(() -> world.tournaments.create(ADMIN, world.request(ORG_A, many, CHESS)))
                .withMessageContaining("at most 20 venues");
        assertThat(world.venueLookups()).isZero();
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
        assertThat(world.venueLookups()).isZero();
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
        NewTournament request = new NewTournament(ORG_A, Set.of(VENUE), CHESS, " ", null, elimination(Seeding.MANUAL, false),
                ScoringPolicy.DEFAULT, 2, null, null, null);

        assertThatIllegalArgumentException().isThrownBy(() -> world.tournaments.create(MANAGER_A, request))
                .withMessage("The name has from 1 to 120 characters");
        assertThat(world.catalogLookups()).isZero();
        assertThat(world.venueLookups()).isZero();
        assertThat(world.repository.saves()).isZero();
    }
}
