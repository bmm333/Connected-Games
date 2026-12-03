package com.connectedgames.tournament.domain.standing;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

import com.connectedgames.tournament.domain.ParticipantId;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.bracket.Bracket;
import com.connectedgames.tournament.domain.match.Entrant;
import com.connectedgames.tournament.domain.match.Outcome;
import com.connectedgames.tournament.domain.match.TournamentMatch;

public final class RoundRobinStandings {

    private enum Result { WIN, DRAW, LOSS }

    private record Played(Tally opponent, Result result) {
    }

    private static final class Tally {

        private final Entrant entrant;
        private final List<Played> played = new ArrayList<>();
        private int wins;
        private int draws;
        private int losses;
        private int scoreFor;
        private int scoreAgainst;
        private BigDecimal points = BigDecimal.ZERO;

        private Tally(Entrant entrant) {
            this.entrant = entrant;
        }

        private void add(Tally opponent, Result result, int scored, int conceded) {
            switch (result) {
                case WIN -> wins++;
                case DRAW -> draws++;
                case LOSS -> losses++;
            }
            scoreFor += scored;
            scoreAgainst += conceded;
            played.add(new Played(opponent, result));
        }
    }

    private RoundRobinStandings() {
    }

    public static List<Standing> of(Bracket bracket, ScoringPolicy scoring) {
        Objects.requireNonNull(bracket, "bracket");
        Objects.requireNonNull(scoring, "scoring");
        Map<ParticipantId, Tally> tallies = new LinkedHashMap<>();
        for (TournamentMatch match : bracket.matches()) {
            tallies.computeIfAbsent(match.red().id(), id -> new Tally(match.red()));
            tallies.computeIfAbsent(match.blue().id(), id -> new Tally(match.blue()));
        }
        for (TournamentMatch match : bracket.matches()) {
            Outcome outcome = match.outcome();
            if (outcome == null) {
                continue;
            }
            Tally red = tallies.get(match.red().id());
            Tally blue = tallies.get(match.blue().id());
            red.add(blue, resultOf(outcome, Side.RED), outcome.redScore(), outcome.blueScore());
            blue.add(red, resultOf(outcome, Side.BLUE), outcome.blueScore(), outcome.redScore());
        }
        for (Tally tally : tallies.values()) {
            tally.points = scoring.pointsFor(tally.wins, tally.draws, tally.losses);
        }

        List<List<Tally>> ranking = new ArrayList<>();
        for (List<Tally> tied : split(new ArrayList<>(tallies.values()), tally -> tally.points)) {
            ranking.addAll(refine(tied, scoring, 0));
        }

        List<Standing> standings = new ArrayList<>();
        int ahead = 0;
        for (List<Tally> group : ranking) {
            for (Tally tally : group) {
                standings.add(new Standing(ahead + 1, tally.entrant, tally.wins + tally.draws + tally.losses,
                        tally.wins, tally.draws, tally.losses, tally.points, tally.scoreFor, tally.scoreAgainst,
                        null));
            }
            ahead += group.size();
        }
        return List.copyOf(standings);
    }

    private static Result resultOf(Outcome outcome, Side side) {
        if (outcome.isDraw()) {
            return Result.DRAW;
        }
        return outcome.winnerSide() == side ? Result.WIN : Result.LOSS;
    }

    private static List<List<Tally>> refine(List<Tally> tied, ScoringPolicy scoring, int index) {
        if (tied.size() == 1 || index == scoring.tiebreakers().size()) {
            return List.of(tied);
        }
        Tiebreaker tiebreaker = scoring.tiebreakers().get(index);
        List<List<Tally>> refined = new ArrayList<>();
        for (List<Tally> part : split(tied, keyOf(tiebreaker, tied, scoring))) {
            refined.addAll(refine(part, scoring, index + 1));
        }
        return refined;
    }

    private static Function<Tally, BigDecimal> keyOf(Tiebreaker tiebreaker, List<Tally> tied, ScoringPolicy scoring) {
        return switch (tiebreaker) {
            case WINS -> tally -> BigDecimal.valueOf(tally.wins);
            case SCORE_DIFFERENCE -> tally -> BigDecimal.valueOf(tally.scoreFor - tally.scoreAgainst);
            case SCORE_FOR -> tally -> BigDecimal.valueOf(tally.scoreFor);
            case HEAD_TO_HEAD -> tally -> tally.played.stream()
                    .filter(played -> tied.contains(played.opponent()))
                    .map(played -> pointsOf(played.result(), scoring))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            case BUCHHOLZ -> tally -> tally.played.stream()
                    .map(played -> played.opponent().points)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        };
    }

    private static BigDecimal pointsOf(Result result, ScoringPolicy scoring) {
        return switch (result) {
            case WIN -> scoring.win();
            case DRAW -> scoring.draw();
            case LOSS -> scoring.loss();
        };
    }

    private static List<List<Tally>> split(List<Tally> tallies, Function<Tally, BigDecimal> key) {
        List<Tally> sorted = new ArrayList<>(tallies);
        sorted.sort(Comparator.comparing(key, Comparator.reverseOrder()));
        List<List<Tally>> groups = new ArrayList<>();
        for (Tally tally : sorted) {
            List<Tally> last = groups.isEmpty() ? null : groups.get(groups.size() - 1);
            if (last != null && key.apply(last.get(0)).compareTo(key.apply(tally)) == 0) {
                last.add(tally);
            } else {
                groups.add(new ArrayList<>(List.of(tally)));
            }
        }
        return groups;
    }
}
