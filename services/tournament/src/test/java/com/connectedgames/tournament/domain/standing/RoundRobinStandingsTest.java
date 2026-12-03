package com.connectedgames.tournament.domain.standing;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import com.connectedgames.tournament.domain.bracket.Bracket;

import static com.connectedgames.tournament.domain.bracket.BracketFixtures.playRoundRobin;
import static com.connectedgames.tournament.domain.bracket.BracketFixtures.result;
import static com.connectedgames.tournament.domain.bracket.BracketFixtures.roundRobin;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

class RoundRobinStandingsTest {

    private static ScoringPolicy policy(int win, int draw, int loss, Tiebreaker... tiebreakers) {
        return new ScoringPolicy(BigDecimal.valueOf(win), BigDecimal.valueOf(draw), BigDecimal.valueOf(loss),
                List.of(tiebreakers));
    }

    private static List<Standing> standings(Bracket bracket) {
        return RoundRobinStandings.of(bracket, ScoringPolicy.DEFAULT);
    }

    private static List<String> names(List<Standing> standings) {
        return standings.stream().map(standing -> standing.entrant().id().value()).toList();
    }

    private static List<Integer> ranks(List<Standing> standings) {
        return standings.stream().map(Standing::rank).toList();
    }

    private static Map<String, Standing> byName(List<Standing> standings) {
        return standings.stream().collect(Collectors.toMap(s -> s.entrant().id().value(), Function.identity()));
    }

    @Test
    void withoutResultsEveryoneIsFirstAndHasPlayedNothing() {
        List<Standing> standings = standings(roundRobin(4, 1));

        assertThat(names(standings)).containsExactlyInAnyOrder("p1", "p2", "p3", "p4");
        assertThat(ranks(standings)).containsOnly(1);
        assertThat(standings).allSatisfy(standing -> {
            assertThat(standing.played()).isZero();
            assertThat(standing.points()).isEqualByComparingTo("0");
            assertThat(standing.eliminatedInRound()).isNull();
        });
    }

    @Test
    void everyEntrantIsListedOnceWhateverTheCount() {
        assertThat(names(standings(roundRobin(7, 2)))).hasSize(7).doesNotHaveDuplicates();
        assertThat(names(standings(roundRobin(2, 1)))).hasSize(2);
    }

    @Test
    void theTableCountsWinsDrawsLossesAndScores() {
        Bracket bracket = roundRobin(3, 1);
        bracket = result(bracket, "p1", "p2", 3, 1);
        bracket = result(bracket, "p2", "p3", 2, 0);
        bracket = result(bracket, "p1", "p3", 1, 1);

        List<Standing> standings = standings(bracket);
        Map<String, Standing> byName = byName(standings);

        assertThat(names(standings)).containsExactly("p1", "p2", "p3");
        assertThat(ranks(standings)).containsExactly(1, 2, 3);
        Standing first = byName.get("p1");
        assertThat(first.played()).isEqualTo(2);
        assertThat(first.wins()).isEqualTo(1);
        assertThat(first.draws()).isEqualTo(1);
        assertThat(first.losses()).isZero();
        assertThat(first.points()).isEqualByComparingTo("4");
        assertThat(first.scoreFor()).isEqualTo(4);
        assertThat(first.scoreAgainst()).isEqualTo(2);
        Standing second = byName.get("p2");
        assertThat(second.played()).isEqualTo(2);
        assertThat(second.wins()).isEqualTo(1);
        assertThat(second.draws()).isZero();
        assertThat(second.losses()).isEqualTo(1);
        assertThat(second.points()).isEqualByComparingTo("3");
        assertThat(second.scoreFor()).isEqualTo(3);
        assertThat(second.scoreAgainst()).isEqualTo(3);
        Standing third = byName.get("p3");
        assertThat(third.played()).isEqualTo(2);
        assertThat(third.wins()).isZero();
        assertThat(third.draws()).isEqualTo(1);
        assertThat(third.losses()).isEqualTo(1);
        assertThat(third.points()).isEqualByComparingTo("1");
        assertThat(third.scoreFor()).isEqualTo(1);
        assertThat(third.scoreAgainst()).isEqualTo(3);
    }

    @Test
    void theSidesDoNotMatterWhenCounting() {
        Bracket forward = result(roundRobin(4, 1), "p1", "p4", 5, 2);
        Bracket backward = result(roundRobin(4, 1), "p4", "p1", 2, 5);

        assertThat(byName(standings(forward)).get("p1").scoreFor()).isEqualTo(5);
        assertThat(byName(standings(backward)).get("p1").scoreFor()).isEqualTo(5);
        assertThat(byName(standings(forward)).get("p4").scoreAgainst()).isEqualTo(5);
        assertThat(byName(standings(backward)).get("p4").scoreAgainst()).isEqualTo(5);
    }

    @Test
    void theEntrantThatAppearsLastCanLead() {
        Bracket bracket = roundRobin(4, 1);
        bracket = result(bracket, "p3", "p1", 2, 0);
        bracket = result(bracket, "p3", "p2", 2, 0);
        bracket = result(bracket, "p3", "p4", 2, 0);

        List<Standing> standings = standings(bracket);

        assertThat(names(standings).get(0)).isEqualTo("p3");
        assertThat(standings.get(0).rank()).isEqualTo(1);
        assertThat(standings.get(0).points()).isEqualByComparingTo("9");
    }

    @Test
    void thePointsComeFromTheScoringPolicy() {
        Bracket bracket = roundRobin(3, 1);
        bracket = result(bracket, "p1", "p2", 3, 1);
        bracket = result(bracket, "p2", "p3", 2, 0);
        bracket = result(bracket, "p1", "p3", 1, 1);

        Map<String, Standing> byName = byName(RoundRobinStandings.of(bracket, policy(2, 1, 0)));

        assertThat(byName.get("p1").points()).isEqualByComparingTo("3");
        assertThat(byName.get("p2").points()).isEqualByComparingTo("2");
        assertThat(byName.get("p3").points()).isEqualByComparingTo("1");
    }

    @Test
    void aLossCanBeWorthPoints() {
        Bracket bracket = roundRobin(3, 1);
        bracket = result(bracket, "p1", "p2", 3, 1);
        bracket = result(bracket, "p2", "p3", 2, 0);
        bracket = result(bracket, "p1", "p3", 1, 1);

        List<Standing> standings = RoundRobinStandings.of(bracket, policy(3, 1, 1));

        assertThat(byName(standings).get("p1").points()).isEqualByComparingTo("4");
        assertThat(byName(standings).get("p2").points()).isEqualByComparingTo("4");
        assertThat(byName(standings).get("p3").points()).isEqualByComparingTo("2");
        assertThat(ranks(standings)).containsExactly(1, 1, 3);
    }

    @Test
    void whoHasNotPlayedStaysBehind() {
        List<Standing> standings = standings(result(roundRobin(4, 1), "p1", "p2", 1, 0));

        assertThat(names(standings).get(0)).isEqualTo("p1");
        assertThat(names(standings).get(3)).isEqualTo("p2");
        assertThat(ranks(standings)).containsExactly(1, 2, 2, 4);
    }

    @Test
    void aDrawGivesAPointToBoth() {
        List<Standing> standings = standings(result(roundRobin(2, 1), "p1", "p2", 1, 1));

        assertThat(ranks(standings)).containsExactly(1, 1);
        assertThat(standings).allSatisfy(standing -> {
            assertThat(standing.draws()).isEqualTo(1);
            assertThat(standing.points()).isEqualByComparingTo("1");
        });
    }

    @Test
    void theLegsAreAddedUp() {
        Bracket bracket = roundRobin(2, 2);
        bracket = bracket.recordResult(bracket.matches().get(0).id(),
                com.connectedgames.tournament.domain.bracket.BracketFixtures.manual(
                        com.connectedgames.tournament.domain.Side.RED, 2, 0));
        bracket = bracket.recordResult(bracket.matches().get(1).id(),
                com.connectedgames.tournament.domain.bracket.BracketFixtures.manual(
                        com.connectedgames.tournament.domain.Side.BLUE, 0, 2));

        Standing leader = standings(bracket).get(0);

        assertThat(leader.entrant().id().value()).isEqualTo("p1");
        assertThat(leader.played()).isEqualTo(2);
        assertThat(leader.wins()).isEqualTo(2);
        assertThat(leader.points()).isEqualByComparingTo("6");
        assertThat(leader.scoreFor()).isEqualTo(4);
    }

    private static Bracket twoWinners(int firstFor, int firstAgainst, int secondFor, int secondAgainst) {
        Bracket bracket = roundRobin(4, 1);
        bracket = result(bracket, "p1", "p3", firstFor, firstAgainst);
        return result(bracket, "p2", "p4", secondFor, secondAgainst);
    }

    @Test
    void theScoreDifferenceBreaksATie() {
        List<Standing> standings = standings(twoWinners(3, 1, 2, 1));

        assertThat(names(standings)).containsExactly("p1", "p2", "p4", "p3");
        assertThat(ranks(standings)).containsExactly(1, 2, 3, 4);
    }

    @Test
    void theScoreForBreaksATieInTheDifference() {
        List<Standing> standings = standings(twoWinners(3, 1, 4, 2));

        assertThat(names(standings)).containsExactly("p2", "p1", "p4", "p3");
        assertThat(ranks(standings)).containsExactly(1, 2, 3, 4);
    }

    @Test
    void whoIsTiedOnEverythingSharesTheRank() {
        List<Standing> standings = standings(twoWinners(2, 1, 2, 1));

        assertThat(names(standings).subList(0, 2)).containsExactlyInAnyOrder("p1", "p2");
        assertThat(names(standings).subList(2, 4)).containsExactlyInAnyOrder("p3", "p4");
        assertThat(ranks(standings)).containsExactly(1, 1, 3, 3);
    }

    @Test
    void theOrderOfTheTiebreakersMatters() {
        Bracket bracket = twoWinners(3, 1, 5, 4);

        List<Standing> differenceFirst = RoundRobinStandings.of(bracket,
                policy(3, 1, 0, Tiebreaker.SCORE_DIFFERENCE, Tiebreaker.SCORE_FOR));
        List<Standing> scoreFirst = RoundRobinStandings.of(bracket,
                policy(3, 1, 0, Tiebreaker.SCORE_FOR, Tiebreaker.SCORE_DIFFERENCE));

        assertThat(names(differenceFirst).get(0)).isEqualTo("p1");
        assertThat(names(scoreFirst).get(0)).isEqualTo("p2");
    }

    @Test
    void withoutTiebreakersTheTiedShareTheRank() {
        List<Standing> standings = RoundRobinStandings.of(twoWinners(9, 0, 1, 0), policy(3, 1, 0));

        assertThat(ranks(standings)).containsExactly(1, 1, 3, 3);
    }

    private static Bracket winsAgainstPoints() {
        Bracket bracket = roundRobin(4, 1);
        bracket = result(bracket, "p1", "p3", 1, 0);
        bracket = result(bracket, "p4", "p1", 1, 0);
        bracket = result(bracket, "p2", "p3", 0, 0);
        return result(bracket, "p2", "p4", 0, 0);
    }

    @Test
    void theWinsBreakATieInThePoints() {
        List<Standing> standings = RoundRobinStandings.of(winsAgainstPoints(), policy(2, 1, 0, Tiebreaker.WINS));

        assertThat(names(standings)).containsExactly("p4", "p1", "p2", "p3");
        assertThat(ranks(standings)).containsExactly(1, 2, 3, 4);
    }

    @Test
    void withoutTheWinsTheyStayTied() {
        List<Standing> standings = RoundRobinStandings.of(winsAgainstPoints(), policy(2, 1, 0));

        assertThat(names(standings).get(0)).isEqualTo("p4");
        assertThat(ranks(standings)).containsExactly(1, 2, 2, 4);
    }

    @Test
    void theWinsDoNotFollowTheLosses() {
        Bracket bracket = roundRobin(3, 1);
        bracket = result(bracket, "p1", "p2", 1, 0);
        bracket = result(bracket, "p3", "p2", 1, 0);

        List<Standing> standings = RoundRobinStandings.of(bracket, policy(2, 1, 1, Tiebreaker.WINS));

        assertThat(names(standings).get(2)).isEqualTo("p2");
        assertThat(ranks(standings)).containsExactly(1, 1, 3);
    }

    @Test
    void theScoreForIsNotTheScoreAgainst() {
        List<Standing> standings = RoundRobinStandings.of(twoWinners(5, 0, 4, 3),
                policy(3, 1, 0, Tiebreaker.SCORE_FOR));

        assertThat(names(standings).get(0)).isEqualTo("p1");
        assertThat(names(standings).get(1)).isEqualTo("p2");
        assertThat(ranks(standings)).containsExactly(1, 2, 3, 4);
    }

    private static Bracket headToHead() {
        Bracket bracket = roundRobin(4, 1);
        bracket = result(bracket, "p2", "p1", 1, 0);
        bracket = result(bracket, "p1", "p3", 9, 0);
        bracket = result(bracket, "p1", "p4", 9, 0);
        bracket = result(bracket, "p2", "p3", 1, 0);
        bracket = result(bracket, "p4", "p2", 1, 0);
        return result(bracket, "p3", "p4", 1, 0);
    }

    @Test
    void theDirectMatchBreaksATie() {
        List<Standing> standings = RoundRobinStandings.of(headToHead(),
                policy(3, 1, 0, Tiebreaker.HEAD_TO_HEAD, Tiebreaker.SCORE_DIFFERENCE));

        assertThat(names(standings)).containsExactly("p2", "p1", "p3", "p4");
        assertThat(ranks(standings)).containsExactly(1, 2, 3, 4);
    }

    @Test
    void withoutTheDirectMatchTheDifferenceDecides() {
        List<Standing> standings = RoundRobinStandings.of(headToHead(),
                policy(3, 1, 0, Tiebreaker.SCORE_DIFFERENCE));

        assertThat(names(standings).get(0)).isEqualTo("p1");
    }

    @Test
    void aCycleOfDirectMatchesFallsThroughToTheNextTiebreaker() {
        Bracket bracket = roundRobin(3, 1);
        bracket = result(bracket, "p1", "p2", 1, 0);
        bracket = result(bracket, "p2", "p3", 5, 0);
        bracket = result(bracket, "p3", "p1", 1, 0);

        List<Standing> standings = RoundRobinStandings.of(bracket,
                policy(3, 1, 0, Tiebreaker.HEAD_TO_HEAD, Tiebreaker.SCORE_DIFFERENCE));

        assertThat(names(standings)).containsExactly("p2", "p1", "p3");
        assertThat(ranks(standings)).containsExactly(1, 2, 3);
    }

    @Test
    void aCycleWithNothingElseLeavesThemTied() {
        Bracket bracket = roundRobin(3, 1);
        bracket = result(bracket, "p1", "p2", 1, 0);
        bracket = result(bracket, "p2", "p3", 1, 0);
        bracket = result(bracket, "p3", "p1", 1, 0);

        List<Standing> standings = RoundRobinStandings.of(bracket, policy(3, 1, 0, Tiebreaker.HEAD_TO_HEAD));

        assertThat(ranks(standings)).containsExactly(1, 1, 1);
    }

    @Test
    void theDirectMatchCountsDrawsToo() {
        Bracket bracket = roundRobin(4, 1);
        bracket = result(bracket, "p1", "p2", 2, 2);
        bracket = result(bracket, "p1", "p3", 1, 0);
        bracket = result(bracket, "p2", "p4", 1, 0);
        bracket = result(bracket, "p3", "p4", 0, 5);

        List<Standing> standings = RoundRobinStandings.of(bracket, policy(3, 1, 0, Tiebreaker.HEAD_TO_HEAD));

        assertThat(byName(standings).get("p1").points()).isEqualByComparingTo("4");
        assertThat(byName(standings).get("p2").points()).isEqualByComparingTo("4");
        assertThat(ranks(standings).subList(0, 2)).containsExactly(1, 1);
    }

    @Test
    void theOpponentsPointsBreakATie() {
        Bracket bracket = roundRobin(4, 1);
        bracket = result(bracket, "p1", "p3", 1, 0);
        bracket = result(bracket, "p2", "p4", 1, 0);
        bracket = result(bracket, "p3", "p4", 1, 0);

        List<Standing> standings = RoundRobinStandings.of(bracket, policy(3, 1, 0, Tiebreaker.BUCHHOLZ));

        assertThat(names(standings).get(0)).isIn("p1", "p3");
        assertThat(byName(standings).get("p1").rank()).isEqualTo(1);
        assertThat(byName(standings).get("p3").rank()).isEqualTo(1);
        assertThat(byName(standings).get("p2").rank()).isEqualTo(3);
        assertThat(byName(standings).get("p4").rank()).isEqualTo(4);
    }

    @Test
    void aWholePlayedTournamentHasConsistentTotals() {
        Bracket bracket = playRoundRobin(roundRobin(8, 2), 5);

        List<Standing> standings = standings(bracket);

        assertThat(standings).hasSize(8);
        assertThat(standings.stream().mapToInt(Standing::played).sum()).isEqualTo(2 * bracket.matches().size());
        assertThat(standings.stream().mapToInt(Standing::wins).sum())
                .isEqualTo(standings.stream().mapToInt(Standing::losses).sum());
        assertThat(standings.stream().mapToInt(Standing::scoreFor).sum())
                .isEqualTo(standings.stream().mapToInt(Standing::scoreAgainst).sum());
        assertThat(standings).allSatisfy(standing -> assertThat(standing.played()).isEqualTo(14));
        for (int index = 1; index < standings.size(); index++) {
            assertThat(standings.get(index).points()).isLessThanOrEqualTo(standings.get(index - 1).points());
            assertThat(standings.get(index).rank()).isGreaterThanOrEqualTo(standings.get(index - 1).rank());
        }
        assertThat(standings.get(0).rank()).isEqualTo(1);
    }

    @Test
    void theRankIsOnePlusWhoIsAhead() {
        List<Standing> standings = standings(playRoundRobin(roundRobin(9, 1), 3));

        for (Standing standing : standings) {
            long ahead = standings.stream().filter(other -> other.points().compareTo(standing.points()) > 0).count();
            if (standings.stream().noneMatch(other -> other != standing && other.points().equals(standing.points()))) {
                assertThat(standing.rank()).isEqualTo((int) ahead + 1);
            }
        }
    }

    @Test
    void everythingIsRequired() {
        Bracket bracket = roundRobin(3, 1);

        assertThatNullPointerException().isThrownBy(() -> RoundRobinStandings.of(null, ScoringPolicy.DEFAULT));
        assertThatNullPointerException().isThrownBy(() -> RoundRobinStandings.of(bracket, null));
    }
}
