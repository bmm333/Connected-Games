package com.connectedgames.tournament.domain.bracket;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.tournament.domain.ParticipantId;
import com.connectedgames.tournament.domain.ResultSource;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.match.Advance;
import com.connectedgames.tournament.domain.match.Entrant;
import com.connectedgames.tournament.domain.match.Outcome;
import com.connectedgames.tournament.domain.match.TournamentMatch;
import com.connectedgames.tournament.domain.match.TournamentMatchStatus;

import static com.connectedgames.tournament.domain.bracket.BracketFixtures.NOW;
import static com.connectedgames.tournament.domain.bracket.BracketFixtures.between;
import static com.connectedgames.tournament.domain.bracket.BracketFixtures.bracket;
import static com.connectedgames.tournament.domain.bracket.BracketFixtures.fromMatch;
import static com.connectedgames.tournament.domain.bracket.BracketFixtures.manual;
import static com.connectedgames.tournament.domain.bracket.BracketFixtures.playRoundRobin;
import static com.connectedgames.tournament.domain.bracket.BracketFixtures.result;
import static com.connectedgames.tournament.domain.bracket.BracketFixtures.roundRobin;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BracketRoundRobinTest {

    private static Entrant entrant(String id) {
        return new Entrant(new ParticipantId(id), id);
    }

    private static TournamentMatch match(long id, int round, int slot, Entrant red, Entrant blue) {
        return new TournamentMatch(new TournamentMatchId(new UUID(1, id)), round, slot, false, red, blue, null,
                null, null);
    }

    @Test
    void aBracketIsAnEliminationByDefault() {
        assertThat(bracket(4, false).kind()).isEqualTo(BracketKind.ELIMINATION);
    }

    @Test
    void aRoundRobinKeepsItsKind() {
        Bracket bracket = roundRobin(4, 1);

        assertThat(bracket.kind()).isEqualTo(BracketKind.ROUND_ROBIN);
        assertThat(result(bracket, "p1", "p2", 1, 0).kind()).isEqualTo(BracketKind.ROUND_ROBIN);
    }

    @Test
    void theKindIsRequired() {
        assertThatThrownBy(() -> new Bracket(roundRobin(3, 1).matches(), null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void theRoundsAreTheRoundsOfAllTheLegs() {
        assertThat(roundRobin(4, 1).rounds()).isEqualTo(3);
        assertThat(roundRobin(4, 2).rounds()).isEqualTo(6);
        assertThat(roundRobin(5, 1).rounds()).isEqualTo(5);
    }

    @Test
    void aDrawIsAResult() {
        Bracket bracket = roundRobin(4, 1);
        TournamentMatch target = between(bracket, "p1", "p2");

        Bracket updated = bracket.recordResult(target.id(), manual(null, 2, 2));

        TournamentMatch played = updated.find(target.id()).orElseThrow();
        assertThat(played.status()).isEqualTo(TournamentMatchStatus.COMPLETED);
        assertThat(played.outcome().isDraw()).isTrue();
        assertThat(played.winner()).isNull();
        assertThat(played.loser()).isNull();
    }

    @Test
    void aDrawLeavesTheOtherMatchesAlone() {
        Bracket bracket = roundRobin(4, 1);
        TournamentMatch target = between(bracket, "p1", "p2");

        Bracket updated = bracket.recordResult(target.id(), manual(null, 2, 2));

        for (TournamentMatch each : bracket.matches()) {
            if (!each.id().equals(target.id())) {
                assertThat(updated.find(each.id())).contains(each);
            }
        }
        assertThat(updated.matches()).hasSameSizeAs(bracket.matches());
    }

    @Test
    void aSingleEliminationStillRefusesADraw() {
        Bracket bracket = bracket(4, false);
        TournamentMatch first = bracket.matches().get(0);

        assertThatIllegalArgumentException()
                .isThrownBy(() -> bracket.recordResult(first.id(), manual(null, 1, 1)));
    }

    @Test
    void aWinIsAResultToo() {
        Bracket bracket = roundRobin(4, 1);
        TournamentMatch target = between(bracket, "p1", "p4");

        Bracket updated = bracket.recordResult(target.id(), manual(Side.RED, 3, 1));

        assertThat(updated.find(target.id()).orElseThrow().winner()).isEqualTo(target.red());
    }

    @Test
    void itIsCompleteWhenEveryMatchHasAResult() {
        Bracket bracket = roundRobin(4, 1);
        assertThat(bracket.isComplete()).isFalse();

        Bracket current = bracket;
        for (int index = 0; index < bracket.matches().size() - 1; index++) {
            current = current.recordResult(bracket.matches().get(index).id(), manual(null, 0, 0));
            assertThat(current.isComplete()).isFalse();
        }
        current = current.recordResult(bracket.matches().get(bracket.matches().size() - 1).id(), manual(null, 0, 0));

        assertThat(current.isComplete()).isTrue();
    }

    @Test
    void aWholeRoundRobinCanBePlayed() {
        Bracket played = playRoundRobin(roundRobin(7, 2), 11);

        assertThat(played.isComplete()).isTrue();
        assertThat(played.matches()).allSatisfy(each -> assertThat(each.outcome()).isNotNull());
    }

    @Test
    void thereIsNoFinalAndNoChampion() {
        Bracket bracket = roundRobin(4, 1);

        assertThatIllegalStateException().isThrownBy(bracket::finalMatch);
        assertThatIllegalStateException().isThrownBy(bracket::champion);
        assertThat(bracket.thirdPlaceMatch()).isEmpty();
    }

    @Test
    void anUnknownMatchIsRefused() {
        Bracket bracket = roundRobin(4, 1);

        assertThatThrownBy(() -> bracket.recordResult(new TournamentMatchId(UUID.randomUUID()), manual(null, 1, 1)))
                .isInstanceOf(UnknownTournamentMatchException.class);
    }

    @Test
    void aByeCannotBeRecorded() {
        Bracket bracket = roundRobin(4, 1);
        TournamentMatch first = bracket.matches().get(0);
        Outcome bye = new Outcome(Side.RED, 0, 0, ResultSource.BYE, null, NOW);

        assertThatIllegalArgumentException().isThrownBy(() -> bracket.recordResult(first.id(), bye));
    }

    @Test
    void aManualResultCanBeCorrected() {
        Bracket bracket = roundRobin(4, 1);
        TournamentMatch target = between(bracket, "p1", "p2");
        Bracket first = bracket.recordResult(target.id(), manual(Side.RED, 2, 1));

        Bracket corrected = first.recordResult(target.id(), manual(null, 1, 1));

        assertThat(corrected.find(target.id()).orElseThrow().outcome().isDraw()).isTrue();
    }

    @Test
    void theSameResultChangesNothing() {
        Bracket bracket = roundRobin(4, 1);
        TournamentMatch target = between(bracket, "p1", "p2");
        Bracket first = bracket.recordResult(target.id(), manual(Side.RED, 2, 1));

        assertThat(first.recordResult(target.id(), manual(Side.RED, 2, 1))).isSameAs(first);
    }

    @Test
    void theResultOfAMatchCannotBeReplaced() {
        Bracket bracket = roundRobin(4, 1);
        TournamentMatch target = between(bracket, "p1", "p2");
        Bracket first = bracket.recordResult(target.id(), fromMatch(Side.RED, 2, 1));

        assertThatThrownBy(() -> first.recordResult(target.id(), manual(Side.BLUE, 0, 3)))
                .isInstanceOf(ResultNotAllowedException.class);
    }

    @Test
    void aMatchWithoutAnEntrantIsNotARoundRobin() {
        List<TournamentMatch> matches = List.of(match(1, 1, 0, entrant("a"), null));

        assertThatIllegalArgumentException().isThrownBy(() -> new Bracket(matches, BracketKind.ROUND_ROBIN));
    }

    @Test
    void thereIsNoThirdPlaceInARoundRobin() {
        TournamentMatch third = new TournamentMatch(new TournamentMatchId(new UUID(1, 1)), 1, 0, true,
                entrant("a"), entrant("b"), null, null, null);

        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Bracket(List.of(third), BracketKind.ROUND_ROBIN));
    }

    @Test
    void thereIsNoAdvanceInARoundRobin() {
        TournamentMatchId next = new TournamentMatchId(new UUID(1, 2));
        TournamentMatch winnerGoes = new TournamentMatch(new TournamentMatchId(new UUID(1, 1)), 1, 0, false,
                entrant("a"), entrant("b"), new Advance(next, Side.RED), null, null);
        TournamentMatch loserGoes = new TournamentMatch(new TournamentMatchId(new UUID(1, 3)), 1, 1, false,
                entrant("c"), entrant("d"), null, new Advance(next, Side.BLUE), null);

        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Bracket(List.of(winnerGoes), BracketKind.ROUND_ROBIN));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Bracket(List.of(loserGoes), BracketKind.ROUND_ROBIN));
    }

    @Test
    void aParticipantPlaysOnceARound() {
        List<TournamentMatch> asRed = List.of(match(1, 1, 0, entrant("a"), entrant("b")),
                match(2, 1, 1, entrant("a"), entrant("c")));
        List<TournamentMatch> asBlue = List.of(match(1, 1, 0, entrant("a"), entrant("b")),
                match(2, 1, 1, entrant("c"), entrant("b")));

        assertThatIllegalArgumentException().isThrownBy(() -> new Bracket(asRed, BracketKind.ROUND_ROBIN));
        assertThatIllegalArgumentException().isThrownBy(() -> new Bracket(asBlue, BracketKind.ROUND_ROBIN));
    }

    @Test
    void theSameParticipantCanPlayInAnotherRound() {
        List<TournamentMatch> matches = List.of(match(1, 1, 0, entrant("a"), entrant("b")),
                match(2, 2, 0, entrant("a"), entrant("c")));

        assertThat(new Bracket(matches, BracketKind.ROUND_ROBIN).matches()).hasSize(2);
    }

    @Test
    void aDrawIsAcceptedWhenTheBracketIsBuilt() {
        TournamentMatch drawn = new TournamentMatch(new TournamentMatchId(new UUID(1, 1)), 1, 0, false,
                entrant("a"), entrant("b"), null, null, manual(null, 1, 1));

        assertThat(new Bracket(List.of(drawn), BracketKind.ROUND_ROBIN).isComplete()).isTrue();
    }

    @Test
    void aMatchIsNotTwiceInARoundRobin() {
        TournamentMatch one = match(1, 1, 0, entrant("a"), entrant("b"));
        TournamentMatch same = match(1, 2, 0, entrant("a"), entrant("c"));
        List<TournamentMatch> twice = new ArrayList<>(List.of(one, same));

        assertThatIllegalArgumentException().isThrownBy(() -> new Bracket(twice, BracketKind.ROUND_ROBIN));
    }

    @Test
    void aRoundRobinNeedsAMatch() {
        assertThatIllegalArgumentException().isThrownBy(() -> new Bracket(List.of(), BracketKind.ROUND_ROBIN));
    }
}
