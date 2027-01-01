package com.connectedgames.tournament.domain.bracket;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.tournament.domain.ResultSource;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TableId;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.match.MatchTable;
import com.connectedgames.tournament.domain.match.Outcome;
import com.connectedgames.tournament.domain.match.TournamentMatch;
import com.connectedgames.tournament.domain.match.TournamentMatchStatus;

import static com.connectedgames.tournament.domain.bracket.BracketFixtures.NOW;
import static com.connectedgames.tournament.domain.bracket.BracketFixtures.bracket;
import static com.connectedgames.tournament.domain.bracket.BracketFixtures.fromMatch;
import static com.connectedgames.tournament.domain.bracket.BracketFixtures.manual;
import static com.connectedgames.tournament.domain.bracket.BracketFixtures.matchAt;
import static com.connectedgames.tournament.domain.bracket.BracketFixtures.roundRobin;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BracketTableTest {

    private static final MatchTable TABLE = new MatchTable(new VenueId(new UUID(5, 1)), new TableId(new UUID(6, 1)));
    private static final MatchTable OTHER_TABLE = new MatchTable(new VenueId(new UUID(5, 2)),
            new TableId(new UUID(6, 2)));

    private static MatchTable tableOf(Bracket bracket, TournamentMatchId id) {
        return bracket.find(id).orElseThrow().table();
    }

    private static TournamentMatch bye(Bracket bracket) {
        return bracket.matches().stream()
                .filter(match -> match.outcome() != null && match.outcome().source() == ResultSource.BYE)
                .findFirst().orElseThrow();
    }

    @Test
    void aReadyMatchIsPutOnATable() {
        Bracket bracket = bracket(4, false);
        TournamentMatch first = matchAt(bracket, 1, 0);

        Bracket after = bracket.putOnTable(first.id(), TABLE);

        TournamentMatch placed = after.find(first.id()).orElseThrow();
        assertThat(placed.table()).isEqualTo(TABLE);
        assertThat(placed.withTable(null)).isEqualTo(first);
        assertThat(placed.status()).isEqualTo(TournamentMatchStatus.READY);
    }

    @Test
    void theOtherMatchesAndTheOriginalBracketAreLeftAlone() {
        Bracket bracket = bracket(4, false);
        TournamentMatch first = matchAt(bracket, 1, 0);

        Bracket after = bracket.putOnTable(first.id(), TABLE);

        assertThat(tableOf(bracket, first.id())).isNull();
        assertThat(after.kind()).isEqualTo(bracket.kind());
        assertThat(after.matches()).hasSameSizeAs(bracket.matches());
        assertThat(after.matches()).filteredOn(match -> !match.id().equals(first.id()))
                .containsExactlyElementsOf(bracket.matches().stream()
                        .filter(match -> !match.id().equals(first.id())).toList());
    }

    @Test
    void theSameTableAgainGivesTheSameBracket() {
        Bracket bracket = bracket(4, false);
        TournamentMatchId first = matchAt(bracket, 1, 0).id();
        Bracket placed = bracket.putOnTable(first, TABLE);

        assertThat(placed.putOnTable(first, new MatchTable(TABLE.venueId(), TABLE.tableId()))).isSameAs(placed);
    }

    @Test
    void anotherTableMovesTheMatch() {
        Bracket bracket = bracket(4, false);
        TournamentMatchId first = matchAt(bracket, 1, 0).id();

        Bracket moved = bracket.putOnTable(first, TABLE).putOnTable(first, OTHER_TABLE);

        assertThat(tableOf(moved, first)).isEqualTo(OTHER_TABLE);
    }

    @Test
    void twoMatchesCanWaitOnTheSameTable() {
        Bracket bracket = bracket(4, false);
        TournamentMatchId first = matchAt(bracket, 1, 0).id();
        TournamentMatchId second = matchAt(bracket, 1, 1).id();

        Bracket after = bracket.putOnTable(first, TABLE).putOnTable(second, TABLE);

        assertThat(tableOf(after, first)).isEqualTo(TABLE);
        assertThat(tableOf(after, second)).isEqualTo(TABLE);
    }

    @Test
    void aMatchWaitingForItsParticipantsCannotBePutOnATable() {
        Bracket bracket = bracket(4, false);
        TournamentMatch decider = matchAt(bracket, 2, 0);

        assertThatThrownBy(() -> bracket.putOnTable(decider.id(), TABLE))
                .isInstanceOf(ResultNotAllowedException.class)
                .hasMessage("Only a match ready to be played can be put on a table");
    }

    @Test
    void aMatchWithOnlyOneParticipantCannotBePutOnATableEither() {
        Bracket bracket = bracket(4, false);
        Bracket after = bracket.recordResult(matchAt(bracket, 1, 0).id(), manual(Side.RED, 5, 1));
        TournamentMatch decider = matchAt(after, 2, 0);

        assertThat(decider.status()).isEqualTo(TournamentMatchStatus.PENDING);
        assertThatThrownBy(() -> after.putOnTable(decider.id(), TABLE))
                .isInstanceOf(ResultNotAllowedException.class);
    }

    @Test
    void aPlayedMatchCannotBePutOnATable() {
        Bracket bracket = bracket(4, false);
        TournamentMatchId first = matchAt(bracket, 1, 0).id();
        Bracket played = bracket.recordResult(first, manual(Side.RED, 5, 1));

        assertThatThrownBy(() -> played.putOnTable(first, TABLE)).isInstanceOf(ResultNotAllowedException.class);
    }

    @Test
    void aPlayedMatchCannotBeMovedNorPutAgainOnItsTable() {
        Bracket bracket = bracket(4, false);
        TournamentMatchId first = matchAt(bracket, 1, 0).id();
        Bracket played = bracket.putOnTable(first, TABLE).recordResult(first, fromMatch(Side.RED, 5, 1));

        assertThatThrownBy(() -> played.putOnTable(first, OTHER_TABLE))
                .isInstanceOf(ResultNotAllowedException.class);
        assertThatThrownBy(() -> played.putOnTable(first, TABLE)).isInstanceOf(ResultNotAllowedException.class);
        assertThat(tableOf(played, first)).isEqualTo(TABLE);
    }

    @Test
    void aByeIsNotPutOnATable() {
        Bracket bracket = bracket(3, false);
        TournamentMatch bye = bye(bracket);

        assertThatThrownBy(() -> bracket.putOnTable(bye.id(), TABLE)).isInstanceOf(ResultNotAllowedException.class);
        assertThat(bracket.freeTable(bye.id())).isSameAs(bracket);
    }

    @Test
    void anUnknownMatchHasNoTable() {
        Bracket bracket = bracket(4, false);
        TournamentMatchId unknown = new TournamentMatchId(new UUID(9, 9));

        assertThatThrownBy(() -> bracket.putOnTable(unknown, TABLE))
                .isInstanceOf(UnknownTournamentMatchException.class);
        assertThatThrownBy(() -> bracket.freeTable(unknown)).isInstanceOf(UnknownTournamentMatchException.class);
    }

    @Test
    void theTableIsRequired() {
        Bracket bracket = bracket(4, false);

        assertThatNullPointerException().isThrownBy(() -> bracket.putOnTable(matchAt(bracket, 1, 0).id(), null));
    }

    @Test
    void freeingTakesTheMatchOffItsTable() {
        Bracket bracket = bracket(4, false);
        TournamentMatchId first = matchAt(bracket, 1, 0).id();
        Bracket placed = bracket.putOnTable(first, TABLE);

        Bracket freed = placed.freeTable(first);

        assertThat(tableOf(freed, first)).isNull();
        assertThat(freed).isEqualTo(bracket);
        assertThat(tableOf(placed, first)).isEqualTo(TABLE);
    }

    @Test
    void freeingAMatchWithoutATableGivesTheSameBracket() {
        Bracket bracket = bracket(4, false);

        assertThat(bracket.freeTable(matchAt(bracket, 1, 0).id())).isSameAs(bracket);
        assertThat(bracket.freeTable(matchAt(bracket, 2, 0).id())).isSameAs(bracket);
    }

    @Test
    void aResultKeepsTheTableOfTheMatch() {
        Bracket bracket = bracket(4, false);
        TournamentMatchId first = matchAt(bracket, 1, 0).id();
        Outcome outcome = new Outcome(Side.RED, 5, 1, ResultSource.MANUAL, null, NOW, TABLE);

        Bracket played = bracket.putOnTable(first, TABLE).recordResult(first, outcome);

        TournamentMatch done = played.find(first).orElseThrow();
        assertThat(done.table()).isEqualTo(TABLE);
        assertThat(done.outcome()).isEqualTo(outcome);
    }

    @Test
    void aMatchWithAResultKeepsItsTable() {
        Bracket bracket = bracket(4, false);
        TournamentMatchId first = matchAt(bracket, 1, 0).id();
        Bracket played = bracket.putOnTable(first, TABLE).recordResult(first, manual(Side.RED, 5, 1));

        assertThatThrownBy(() -> played.freeTable(first))
                .isInstanceOf(ResultNotAllowedException.class)
                .hasMessage("A match with a result keeps the table where it was played");
    }

    @Test
    void aPlayedMatchWithoutATableStaysWithoutOne() {
        Bracket bracket = bracket(4, false);
        TournamentMatchId first = matchAt(bracket, 1, 0).id();
        Bracket played = bracket.recordResult(first, manual(Side.RED, 5, 1));

        assertThat(played.freeTable(first)).isSameAs(played);
    }

    @Test
    void theNextMatchDoesNotTakeTheTableOfItsFeeders() {
        Bracket bracket = bracket(4, false);
        TournamentMatchId first = matchAt(bracket, 1, 0).id();
        TournamentMatchId second = matchAt(bracket, 1, 1).id();

        Bracket after = bracket.putOnTable(first, TABLE).putOnTable(second, OTHER_TABLE)
                .recordResult(first, manual(Side.RED, 5, 1))
                .recordResult(second, manual(Side.BLUE, 1, 5));

        TournamentMatch decider = matchAt(after, 2, 0);
        assertThat(decider.status()).isEqualTo(TournamentMatchStatus.READY);
        assertThat(decider.table()).isNull();
        assertThat(after.putOnTable(decider.id(), TABLE).find(decider.id()).orElseThrow().table()).isEqualTo(TABLE);
    }

    @Test
    void aCorrectionByHandKeepsTheTable() {
        Bracket bracket = bracket(4, false);
        TournamentMatchId first = matchAt(bracket, 1, 0).id();
        Bracket played = bracket.putOnTable(first, TABLE).recordResult(first, manual(Side.RED, 5, 1));

        Bracket corrected = played.recordResult(first, manual(Side.BLUE, 1, 5));

        assertThat(tableOf(corrected, first)).isEqualTo(TABLE);
    }

    @Test
    void aRoundRobinMatchIsPutOnATableAndFreed() {
        Bracket bracket = roundRobin(4, 1);
        TournamentMatchId first = bracket.matches().get(0).id();

        Bracket placed = bracket.putOnTable(first, TABLE);

        assertThat(placed.kind()).isEqualTo(BracketKind.ROUND_ROBIN);
        assertThat(tableOf(placed, first)).isEqualTo(TABLE);
        assertThat(placed.freeTable(first)).isEqualTo(bracket);
    }
}
