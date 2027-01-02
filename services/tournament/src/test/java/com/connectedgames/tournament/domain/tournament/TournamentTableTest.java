package com.connectedgames.tournament.domain.tournament;

import java.util.Random;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.tournament.domain.ResultSource;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TableId;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.bracket.ResultNotAllowedException;
import com.connectedgames.tournament.domain.bracket.UnknownTournamentMatchException;
import com.connectedgames.tournament.domain.match.MatchTable;
import com.connectedgames.tournament.domain.match.Outcome;
import com.connectedgames.tournament.domain.match.TournamentMatch;

import static com.connectedgames.tournament.domain.tournament.TournamentFixtures.NOW;
import static com.connectedgames.tournament.domain.tournament.TournamentFixtures.byHand;
import static com.connectedgames.tournament.domain.tournament.TournamentFixtures.ids;
import static com.connectedgames.tournament.domain.tournament.TournamentFixtures.match;
import static com.connectedgames.tournament.domain.tournament.TournamentFixtures.openWith;
import static com.connectedgames.tournament.domain.tournament.TournamentFixtures.playAll;
import static com.connectedgames.tournament.domain.tournament.TournamentFixtures.ready;
import static com.connectedgames.tournament.domain.tournament.TournamentFixtures.setup;
import static com.connectedgames.tournament.domain.tournament.TournamentFixtures.started;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TournamentTableTest {

    private static final VenueId FIRST_BAR = new VenueId(new UUID(5, 1));
    private static final VenueId SECOND_BAR = new VenueId(new UUID(5, 2));
    private static final VenueId ELSEWHERE = new VenueId(new UUID(5, 3));
    private static final MatchTable AT_FIRST = new MatchTable(FIRST_BAR, new TableId(new UUID(6, 1)));
    private static final MatchTable AT_SECOND = new MatchTable(SECOND_BAR, new TableId(new UUID(6, 2)));
    private static final MatchTable AT_ELSEWHERE = new MatchTable(ELSEWHERE, new TableId(new UUID(6, 3)));

    private static Tournament overTwoBars(int count) {
        TournamentDetails details = new TournamentDetails("Winter cup", null, Set.of(FIRST_BAR, SECOND_BAR), null,
                null, 2, null);
        return openWith(details, setup(), count).start(NOW.plusSeconds(1000), ids(), new Random(1));
    }

    private static MatchTable tableOf(Tournament tournament, TournamentMatchId id) {
        return tournament.bracket().find(id).orElseThrow().table();
    }

    @Test
    void aMatchIsPutOnATableOfAVenueOfTheTournament() {
        Tournament running = overTwoBars(4);
        TournamentMatchId first = match(running, 1, 0).id();
        TournamentMatchId second = match(running, 1, 1).id();

        Tournament placed = running.putOnTable(first, AT_FIRST).putOnTable(second, AT_SECOND);

        assertThat(tableOf(placed, first)).isEqualTo(AT_FIRST);
        assertThat(tableOf(placed, second)).isEqualTo(AT_SECOND);
        assertThat(tableOf(running, first)).isNull();
    }

    @Test
    void puttingAMatchOnATableChangesNothingElse() {
        Tournament running = overTwoBars(4);

        Tournament placed = running.putOnTable(match(running, 1, 0).id(), AT_FIRST);

        assertThat(placed.id()).isEqualTo(running.id());
        assertThat(placed.status()).isEqualTo(TournamentStatus.IN_PROGRESS);
        assertThat(placed.details()).isEqualTo(running.details());
        assertThat(placed.registrations()).isEqualTo(running.registrations());
        assertThat(placed.startedAt()).isEqualTo(running.startedAt());
        assertThat(placed.currentRound()).isEqualTo(running.currentRound());
        assertThat(placed.standings()).isEqualTo(running.standings());
    }

    @Test
    void aVenueOutsideTheTournamentIsRefused() {
        Tournament running = overTwoBars(4);

        assertThatIllegalArgumentException()
                .isThrownBy(() -> running.putOnTable(match(running, 1, 0).id(), AT_ELSEWHERE))
                .withMessage("The venue is not one of the venues of the tournament");
    }

    @Test
    void aTournamentWithoutVenuesTakesAnyVenue() {
        Tournament legacy = started(4);
        TournamentMatchId first = match(legacy, 1, 0).id();

        assertThat(legacy.details().venueIds()).isEmpty();
        assertThat(tableOf(legacy.putOnTable(first, AT_ELSEWHERE), first)).isEqualTo(AT_ELSEWHERE);
        assertThat(tableOf(legacy.putOnTable(first, AT_FIRST), first)).isEqualTo(AT_FIRST);
    }

    @Test
    void theSameTableAgainGivesTheSameTournament() {
        Tournament running = overTwoBars(4);
        TournamentMatchId first = match(running, 1, 0).id();
        Tournament placed = running.putOnTable(first, AT_FIRST);

        assertThat(placed.putOnTable(first, AT_FIRST)).isSameAs(placed);
    }

    @Test
    void anotherTableMovesTheMatch() {
        Tournament running = overTwoBars(4);
        TournamentMatchId first = match(running, 1, 0).id();

        Tournament moved = running.putOnTable(first, AT_FIRST).putOnTable(first, AT_SECOND);

        assertThat(tableOf(moved, first)).isEqualTo(AT_SECOND);
    }

    @Test
    void freeingTakesTheMatchOffItsTable() {
        Tournament running = overTwoBars(4);
        TournamentMatchId first = match(running, 1, 0).id();

        Tournament freed = running.putOnTable(first, AT_FIRST).freeTable(first);

        assertThat(tableOf(freed, first)).isNull();
        assertThat(freed).isEqualTo(running);
    }

    @Test
    void freeingAMatchWithoutATableGivesTheSameTournament() {
        Tournament running = overTwoBars(4);

        assertThat(running.freeTable(match(running, 1, 0).id())).isSameAs(running);
    }

    @Test
    void onlyATournamentInProgressPutsItsMatchesOnTables() {
        Tournament open = openWith(4);
        Tournament cancelled = started(4).cancel();
        Tournament completed = playAll(started(2), NOW.plusSeconds(2000));
        TournamentMatchId someMatch = new TournamentMatchId(new UUID(9, 9));

        assertThat(completed.status()).isEqualTo(TournamentStatus.COMPLETED);
        for (Tournament tournament : new Tournament[] {open, cancelled, completed}) {
            TournamentMatchId id = tournament.bracket() == null ? someMatch
                    : tournament.bracket().matches().get(0).id();
            assertThatThrownBy(() -> tournament.putOnTable(id, AT_FIRST))
                    .isInstanceOf(TournamentConflictException.class)
                    .hasMessage("The tournament is not in progress");
            assertThatThrownBy(() -> tournament.freeTable(id))
                    .isInstanceOf(TournamentConflictException.class);
        }
    }

    @Test
    void aDraftHasNoTablesEither() {
        Tournament draft = TournamentFixtures.draft();

        assertThatThrownBy(() -> draft.putOnTable(new TournamentMatchId(new UUID(9, 9)), AT_FIRST))
                .isInstanceOf(TournamentConflictException.class);
    }

    @Test
    void theTableIsRequired() {
        Tournament running = overTwoBars(4);

        assertThatNullPointerException().isThrownBy(() -> running.putOnTable(match(running, 1, 0).id(), null));
    }

    @Test
    void theRefusalsOfTheBracketComeThrough() {
        Tournament running = overTwoBars(4);
        TournamentMatch decider = match(running, 2, 0);

        assertThatThrownBy(() -> running.putOnTable(decider.id(), AT_FIRST))
                .isInstanceOf(ResultNotAllowedException.class);
        assertThatThrownBy(() -> running.putOnTable(new TournamentMatchId(new UUID(9, 9)), AT_FIRST))
                .isInstanceOf(UnknownTournamentMatchException.class);
        assertThatThrownBy(() -> running.freeTable(new TournamentMatchId(new UUID(9, 9))))
                .isInstanceOf(UnknownTournamentMatchException.class);
    }

    @Test
    void theVenueIsCheckedBeforeTheMatch() {
        Tournament running = overTwoBars(4);

        assertThatIllegalArgumentException()
                .isThrownBy(() -> running.putOnTable(match(running, 2, 0).id(), AT_ELSEWHERE));
    }

    @Test
    void aResultKeepsTheTableWhereItWasPlayed() {
        Tournament running = overTwoBars(4);
        TournamentMatchId first = match(running, 1, 0).id();
        Outcome outcome = new Outcome(Side.RED, 5, 1, ResultSource.MANUAL, null, NOW, AT_FIRST);

        Tournament played = running.putOnTable(first, AT_FIRST).recordResult(first, outcome, NOW);

        TournamentMatch done = played.bracket().find(first).orElseThrow();
        assertThat(done.table()).isEqualTo(AT_FIRST);
        assertThat(done.outcome().playedAt()).isEqualTo(AT_FIRST);
        assertThatThrownBy(() -> played.freeTable(first)).isInstanceOf(ResultNotAllowedException.class);
        assertThatThrownBy(() -> played.putOnTable(first, AT_SECOND)).isInstanceOf(ResultNotAllowedException.class);
    }

    @Test
    void theLastResultStillCompletesTheTournament() {
        Tournament running = overTwoBars(2);
        TournamentMatchId only = ready(running).id();

        Tournament completed = running.putOnTable(only, AT_SECOND)
                .recordResult(only, byHand(Side.BLUE, 1, 3), NOW.plusSeconds(3000));

        assertThat(completed.status()).isEqualTo(TournamentStatus.COMPLETED);
        assertThat(tableOf(completed, only)).isEqualTo(AT_SECOND);
        assertThatThrownBy(() -> completed.freeTable(only)).isInstanceOf(TournamentConflictException.class);
    }
}
