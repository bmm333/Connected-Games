package com.connectedgames.tournament.application;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.tournament.application.port.in.Caller;
import com.connectedgames.tournament.application.port.in.ManualResult;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TableId;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.bracket.ResultNotAllowedException;
import com.connectedgames.tournament.domain.bracket.UnknownTournamentMatchException;
import com.connectedgames.tournament.domain.match.MatchTable;
import com.connectedgames.tournament.domain.match.TournamentMatch;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentConflictException;

import static com.connectedgames.tournament.application.AppFixtures.ADMIN;
import static com.connectedgames.tournament.application.AppFixtures.FOOSBALL_TABLE;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_A;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_A2;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_B;
import static com.connectedgames.tournament.application.AppFixtures.NOBODY;
import static com.connectedgames.tournament.application.AppFixtures.ORG_A;
import static com.connectedgames.tournament.application.AppFixtures.ORG_B;
import static com.connectedgames.tournament.application.AppFixtures.TABLE;
import static com.connectedgames.tournament.application.AppFixtures.TABLE_A2;
import static com.connectedgames.tournament.application.AppFixtures.TABLE_B;
import static com.connectedgames.tournament.application.AppFixtures.VENUE;
import static com.connectedgames.tournament.application.AppFixtures.VENUE_A2;
import static com.connectedgames.tournament.application.AppFixtures.VENUE_B;
import static com.connectedgames.tournament.application.AppFixtures.playerCaller;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChooseTablesServiceTest {

    private static final MatchTable AT_TABLE = new MatchTable(VENUE, TABLE);
    private static final MatchTable AT_A2 = new MatchTable(VENUE_A2, TABLE_A2);
    private static final MatchTable AT_B = new MatchTable(VENUE_B, TABLE_B);

    private final Harness world = new Harness();

    private Tournament overTwoVenues() {
        return world.startedOver(Set.of(VENUE, VENUE_A2), 4);
    }

    private TournamentMatch stored(Tournament tournament, TournamentMatch match) {
        return world.reload(tournament.id()).bracket().find(match.id()).orElseThrow();
    }

    @Test
    void theOrganizerPutsAReadyMatchOnATable() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.readyMatch(started);
        int saves = world.repository.saves();

        TournamentMatch placed = world.tables.putOnTable(MANAGER_A, started.id(), ready.id(), AT_TABLE);

        assertThat(placed.table()).isEqualTo(AT_TABLE);
        assertThat(placed.id()).isEqualTo(ready.id());
        assertThat(placed.red()).isEqualTo(ready.red());
        assertThat(placed.blue()).isEqualTo(ready.blue());
        assertThat(placed.outcome()).isNull();
        assertThat(stored(started, ready)).isEqualTo(placed);
        assertThat(world.repository.saves()).isEqualTo(saves + 1);
        assertThat(world.tableLookups()).isEqualTo(1);
    }

    @Test
    void theOtherMatchesStayWhereTheyWere() {
        Tournament started = world.started(4);
        TournamentMatch first = world.matchAt(started, 1, 0);
        TournamentMatch second = world.matchAt(started, 1, 1);

        world.tables.putOnTable(MANAGER_A, started.id(), first.id(), AT_TABLE);

        assertThat(stored(started, second).table()).isNull();
    }

    @Test
    void aManagerOfTheVenuePutsAMatchOnItsTable() {
        Tournament started = overTwoVenues();
        TournamentMatch ready = world.readyMatch(started);

        TournamentMatch placed = world.tables.putOnTable(MANAGER_A2, started.id(), ready.id(), AT_A2);

        assertThat(placed.table()).isEqualTo(AT_A2);
        assertThat(stored(started, ready).table()).isEqualTo(AT_A2);
    }

    @Test
    void theOrganizerOfEveryVenueUsesTheTablesOfAll() {
        Tournament started = overTwoVenues();
        Caller both = new Caller(Map.of(VENUE, ORG_A, VENUE_A2, ORG_A), false, null);

        TournamentMatch placed = world.tables.putOnTable(both, started.id(), world.matchAt(started, 1, 0).id(),
                AT_A2);

        assertThat(placed.table()).isEqualTo(AT_A2);
    }

    @Test
    void aManagerOfAnotherVenueCannotUseTheTablesOfThisOne() {
        Tournament started = overTwoVenues();
        TournamentMatch ready = world.readyMatch(started);
        int saves = world.repository.saves();

        assertThatThrownBy(() -> world.tables.putOnTable(MANAGER_A2, started.id(), ready.id(), AT_TABLE))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> world.tables.putOnTable(MANAGER_A, started.id(), ready.id(), AT_A2))
                .isInstanceOf(ForbiddenException.class);
        assertThat(world.repository.saves()).isEqualTo(saves);
        assertThat(world.tableLookups()).isZero();
    }

    @Test
    void aManagerOfAVenueOfAnotherOrganizationIsForbidden() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.readyMatch(started);
        Caller wrongRole = new Caller(Map.of(VENUE, ORG_B), false, null);

        assertThatThrownBy(() -> world.tables.putOnTable(MANAGER_B, started.id(), ready.id(), AT_B))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> world.tables.putOnTable(MANAGER_B, started.id(), ready.id(), AT_TABLE))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> world.tables.putOnTable(wrongRole, started.id(), ready.id(), AT_TABLE))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void aPlayerCannotPutAMatchOnATable() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.readyMatch(started);
        int saves = world.repository.saves();

        assertThatThrownBy(() -> world.tables.putOnTable(playerCaller(1), started.id(), ready.id(), AT_TABLE))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> world.tables.putOnTable(NOBODY, started.id(), ready.id(), AT_TABLE))
                .isInstanceOf(ForbiddenException.class);
        assertThat(world.repository.saves()).isEqualTo(saves);
    }

    @Test
    void aDraftOfAnotherOrganizationDoesNotExist() {
        Tournament draft = world.draft();
        TournamentMatchId match = new TournamentMatchId(new UUID(9, 9));

        assertThatThrownBy(() -> world.tables.putOnTable(MANAGER_B, draft.id(), match, AT_B))
                .isInstanceOf(TournamentNotFoundException.class);
        assertThatThrownBy(() -> world.tables.putOnTable(playerCaller(1), draft.id(), match, AT_TABLE))
                .isInstanceOf(TournamentNotFoundException.class);
        assertThatThrownBy(() -> world.tables.freeTable(MANAGER_B, draft.id(), match))
                .isInstanceOf(TournamentNotFoundException.class);
    }

    @Test
    void aTournamentThatDoesNotExistIsNotFound() {
        TournamentMatchId match = new TournamentMatchId(new UUID(9, 9));

        assertThatThrownBy(() -> world.tables.putOnTable(ADMIN, new TournamentId(new UUID(9, 8)), match, AT_TABLE))
                .isInstanceOf(TournamentNotFoundException.class);
    }

    @Test
    void aTournamentThatHasNotStartedHasNoTables() {
        Tournament open = world.openWithPlayers(2);

        assertThatThrownBy(() -> world.tables.putOnTable(MANAGER_A, open.id(), new TournamentMatchId(new UUID(9, 9)),
                AT_TABLE)).isInstanceOf(TournamentConflictException.class);
        assertThat(world.tableLookups()).isZero();
    }

    @Test
    void aCancelledTournamentHasNoMoreTables() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.readyMatch(started);
        world.tournaments.cancel(MANAGER_A, started.id());

        assertThatThrownBy(() -> world.tables.putOnTable(MANAGER_A, started.id(), ready.id(), AT_TABLE))
                .isInstanceOf(TournamentConflictException.class);
        assertThatThrownBy(() -> world.tables.freeTable(MANAGER_A, started.id(), ready.id()))
                .isInstanceOf(TournamentConflictException.class);
    }

    @Test
    void aVenueOutsideTheTournamentIsRefused() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.readyMatch(started);
        int saves = world.repository.saves();

        assertThatIllegalArgumentException()
                .isThrownBy(() -> world.tables.putOnTable(ADMIN, started.id(), ready.id(), AT_A2))
                .withMessage("The venue is not one of the venues of the tournament");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> world.tables.putOnTable(MANAGER_A2, started.id(), ready.id(), AT_A2));
        assertThat(world.repository.saves()).isEqualTo(saves);
        assertThat(world.tableLookups()).isZero();
    }

    @Test
    void anUnknownTableIsRefused() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.readyMatch(started);
        int saves = world.repository.saves();

        assertThatIllegalArgumentException()
                .isThrownBy(() -> world.tables.putOnTable(MANAGER_A, started.id(), ready.id(),
                        new MatchTable(VENUE, new TableId(new UUID(14, 99)))))
                .withMessage("The table is not a table of the venue");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> world.tables.putOnTable(MANAGER_A, started.id(), ready.id(),
                        new MatchTable(VENUE, TABLE_A2)))
                .withMessage("The table is not a table of the venue");
        assertThat(world.repository.saves()).isEqualTo(saves);
        assertThat(stored(started, ready).table()).isNull();
    }

    @Test
    void aTableOfAnotherGameIsRefused() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.readyMatch(started);
        int saves = world.repository.saves();

        assertThatIllegalArgumentException()
                .isThrownBy(() -> world.tables.putOnTable(MANAGER_A, started.id(), ready.id(),
                        new MatchTable(VENUE, FOOSBALL_TABLE)))
                .withMessage("The table is not for the game of the tournament");
        assertThat(world.repository.saves()).isEqualTo(saves);
        assertThat(stored(started, ready).table()).isNull();
    }

    @Test
    void aTournamentWithoutVenuesTakesTheTablesOfAnyVenueOfItsOrganization() {
        Tournament legacy = world.legacyStarted(1, 2, 3, 4);
        TournamentMatch ready = world.readyMatch(legacy);

        TournamentMatch placed = world.tables.putOnTable(ADMIN, legacy.id(), ready.id(), AT_A2);

        assertThat(placed.table()).isEqualTo(AT_A2);
        assertThat(stored(legacy, ready).table()).isEqualTo(AT_A2);
        assertThat(world.venueLookups()).isEqualTo(1);
    }

    @Test
    void aTournamentWithoutVenuesRefusesAVenueOfAnotherOrganization() {
        Tournament legacy = world.legacyStarted(1, 2, 3, 4);
        TournamentMatch ready = world.readyMatch(legacy);
        int saves = world.repository.saves();

        assertThatIllegalArgumentException()
                .isThrownBy(() -> world.tables.putOnTable(ADMIN, legacy.id(), ready.id(), AT_B))
                .withMessage("The venue is not of the organization of the tournament");
        assertThat(world.repository.saves()).isEqualTo(saves);
        assertThat(world.tableLookups()).isZero();
    }

    @Test
    void aTournamentWithoutVenuesRefusesAnUnknownVenue() {
        Tournament legacy = world.legacyStarted(1, 2, 3, 4);
        TournamentMatch ready = world.readyMatch(legacy);

        assertThatIllegalArgumentException()
                .isThrownBy(() -> world.tables.putOnTable(ADMIN, legacy.id(), ready.id(),
                        new MatchTable(new VenueId(new UUID(12, 99)), TABLE)))
                .withMessage("The venue does not exist");
    }

    @Test
    void aTournamentWithVenuesDoesNotAskWhoOwnsTheVenue() {
        Tournament started = world.started(4);
        int venueLookups = world.venueLookups();

        world.tables.putOnTable(MANAGER_A, started.id(), world.readyMatch(started).id(), AT_TABLE);

        assertThat(world.venueLookups()).isEqualTo(venueLookups);
    }

    @Test
    void theSameTableTwiceChangesNothingAndAsksNoCatalog() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.readyMatch(started);
        TournamentMatch placed = world.tables.putOnTable(MANAGER_A, started.id(), ready.id(), AT_TABLE);
        int saves = world.repository.saves();
        int tableLookups = world.tableLookups();
        int venueLookups = world.venueLookups();

        TournamentMatch again = world.tables.putOnTable(MANAGER_A, started.id(), ready.id(), AT_TABLE);

        assertThat(again).isEqualTo(placed);
        assertThat(world.repository.saves()).isEqualTo(saves);
        assertThat(world.tableLookups()).isEqualTo(tableLookups);
        assertThat(world.venueLookups()).isEqualTo(venueLookups);
    }

    @Test
    void aNewTableMovesTheMatch() {
        Tournament started = overTwoVenues();
        TournamentMatch ready = world.readyMatch(started);
        world.tables.putOnTable(ADMIN, started.id(), ready.id(), AT_TABLE);
        Caller both = new Caller(Map.of(VENUE, ORG_A, VENUE_A2, ORG_A), false, null);

        TournamentMatch moved = world.tables.putOnTable(both, started.id(), ready.id(), AT_A2);

        assertThat(moved.table()).isEqualTo(AT_A2);
        assertThat(stored(started, ready).table()).isEqualTo(AT_A2);
        assertThat(world.tableLookups()).isEqualTo(2);
    }

    @Test
    void aManagerOfTheNewVenueCannotTakeAMatchFromAnotherVenue() {
        Tournament started = overTwoVenues();
        TournamentMatch ready = world.readyMatch(started);
        world.tables.putOnTable(ADMIN, started.id(), ready.id(), AT_TABLE);

        assertThatThrownBy(() -> world.tables.putOnTable(MANAGER_A2, started.id(), ready.id(), AT_A2))
                .isInstanceOf(ForbiddenException.class);
        assertThat(stored(started, ready).table()).isEqualTo(AT_TABLE);
    }

    @Test
    void onlyWhoManagesBothVenuesMovesAMatchFromOneToTheOther() {
        Tournament started = overTwoVenues();
        TournamentMatch ready = world.readyMatch(started);
        world.tables.putOnTable(MANAGER_A2, started.id(), ready.id(), AT_A2);

        assertThatThrownBy(() -> world.tables.putOnTable(MANAGER_A, started.id(), ready.id(), AT_TABLE))
                .isInstanceOf(ForbiddenException.class);
        assertThat(world.tables.putOnTable(ADMIN, started.id(), ready.id(), AT_TABLE).table()).isEqualTo(AT_TABLE);
    }

    @Test
    void aMoveToABadTableKeepsTheOldOne() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.readyMatch(started);
        world.tables.putOnTable(MANAGER_A, started.id(), ready.id(), AT_TABLE);

        assertThatIllegalArgumentException().isThrownBy(() -> world.tables.putOnTable(MANAGER_A, started.id(),
                ready.id(), new MatchTable(VENUE, FOOSBALL_TABLE)));

        assertThat(stored(started, ready).table()).isEqualTo(AT_TABLE);
    }

    @Test
    void anUnknownMatchIsNotFound() {
        Tournament started = world.started(4);
        TournamentMatchId unknown = new TournamentMatchId(new UUID(9, 9));

        assertThatThrownBy(() -> world.tables.putOnTable(MANAGER_A, started.id(), unknown, AT_TABLE))
                .isInstanceOf(UnknownTournamentMatchException.class);
        assertThatThrownBy(() -> world.tables.freeTable(MANAGER_A, started.id(), unknown))
                .isInstanceOf(UnknownTournamentMatchException.class);
    }

    @Test
    void aMatchWaitingForItsParticipantsCannotBePutOnATable() {
        Tournament started = world.started(4);
        TournamentMatch finalMatch = world.matchAt(started, 2, 0);

        assertThatThrownBy(() -> world.tables.putOnTable(MANAGER_A, started.id(), finalMatch.id(), AT_TABLE))
                .isInstanceOf(ResultNotAllowedException.class);
        assertThat(world.tableLookups()).isZero();
    }

    @Test
    void aPlayedMatchCannotBeMovedNorPutAgainOnItsTable() {
        Tournament started = overTwoVenues();
        TournamentMatch ready = world.onTable(world.readyMatch(started), AT_TABLE);
        world.results.record(ADMIN, started.id(), ready.id(), new ManualResult(Side.RED, 3, 1));

        assertThatThrownBy(() -> world.tables.putOnTable(ADMIN, started.id(), ready.id(), AT_A2))
                .isInstanceOf(ResultNotAllowedException.class);
        assertThatThrownBy(() -> world.tables.putOnTable(ADMIN, started.id(), ready.id(), AT_TABLE))
                .isInstanceOf(ResultNotAllowedException.class);
        assertThat(stored(started, ready).table()).isEqualTo(AT_TABLE);
    }

    @Test
    void puttingOnATableLocksTheTournament() {
        Tournament started = world.started(4);
        int before = world.repository.lockedLoads().size();

        world.tables.putOnTable(MANAGER_A, started.id(), world.readyMatch(started).id(), AT_TABLE);

        assertThat(world.repository.lockedLoads()).hasSize(before + 1).endsWith(started.id());
    }

    @Test
    void theOrganizerFreesATable() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.onTable(world.readyMatch(started));
        int saves = world.repository.saves();

        TournamentMatch freed = world.tables.freeTable(MANAGER_A, started.id(), ready.id());

        assertThat(freed.table()).isNull();
        assertThat(stored(started, ready).table()).isNull();
        assertThat(world.repository.saves()).isEqualTo(saves + 1);
    }

    @Test
    void theManagerOfTheVenueOfTheTableFreesIt() {
        Tournament started = overTwoVenues();
        TournamentMatch ready = world.onTable(world.readyMatch(started), AT_A2);

        TournamentMatch freed = world.tables.freeTable(MANAGER_A2, started.id(), ready.id());

        assertThat(freed.table()).isNull();
    }

    @Test
    void aManagerOfAnotherVenueCannotFreeTheTable() {
        Tournament started = overTwoVenues();
        TournamentMatch ready = world.onTable(world.readyMatch(started), AT_TABLE);
        int saves = world.repository.saves();

        assertThatThrownBy(() -> world.tables.freeTable(MANAGER_A2, started.id(), ready.id()))
                .isInstanceOf(ForbiddenException.class);
        assertThat(world.repository.saves()).isEqualTo(saves);
        assertThat(stored(started, ready).table()).isEqualTo(AT_TABLE);
    }

    @Test
    void aPlayerCannotFreeATable() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.onTable(world.readyMatch(started));

        assertThatThrownBy(() -> world.tables.freeTable(playerCaller(1), started.id(), ready.id()))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> world.tables.freeTable(MANAGER_B, started.id(), ready.id()))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> world.tables.freeTable(NOBODY, started.id(), ready.id()))
                .isInstanceOf(ForbiddenException.class);
        assertThat(stored(started, ready).table()).isEqualTo(AT_TABLE);
    }

    @Test
    void freeingAMatchWithoutATableChangesNothing() {
        Tournament started = overTwoVenues();
        TournamentMatch ready = world.readyMatch(started);
        int saves = world.repository.saves();

        TournamentMatch freed = world.tables.freeTable(MANAGER_A2, started.id(), ready.id());

        assertThat(freed).isEqualTo(ready);
        assertThat(world.repository.saves()).isEqualTo(saves);
    }

    @Test
    void onlyAManagerOfTheTournamentFreesAMatchWithoutATable() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.readyMatch(started);

        assertThatThrownBy(() -> world.tables.freeTable(MANAGER_B, started.id(), ready.id()))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> world.tables.freeTable(playerCaller(1), started.id(), ready.id()))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void aMatchWithAResultKeepsItsTable() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.onTable(world.readyMatch(started));
        world.results.record(MANAGER_A, started.id(), ready.id(), new ManualResult(Side.RED, 3, 1));
        int saves = world.repository.saves();

        assertThatThrownBy(() -> world.tables.freeTable(MANAGER_A, started.id(), ready.id()))
                .isInstanceOf(ResultNotAllowedException.class);

        TournamentMatch kept = stored(started, ready);
        assertThat(kept.table()).isEqualTo(AT_TABLE);
        assertThat(kept.outcome().playedAt()).isEqualTo(AT_TABLE);
        assertThat(world.repository.saves()).isEqualTo(saves);
    }

    @Test
    void aFreedMatchCanBePutOnATableAgain() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.onTable(world.readyMatch(started));
        world.tables.freeTable(MANAGER_A, started.id(), ready.id());

        TournamentMatch placed = world.tables.putOnTable(MANAGER_A, started.id(), ready.id(), AT_TABLE);

        assertThat(placed.table()).isEqualTo(AT_TABLE);
    }

    @Test
    void freeingLocksTheTournament() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.onTable(world.readyMatch(started));
        int before = world.repository.lockedLoads().size();

        world.tables.freeTable(MANAGER_A, started.id(), ready.id());

        assertThat(world.repository.lockedLoads()).hasSize(before + 1).endsWith(started.id());
    }
}
