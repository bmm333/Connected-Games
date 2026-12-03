package com.connectedgames.tournament.domain.format;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.bracket.BracketKind;
import com.connectedgames.tournament.domain.match.Entrant;
import com.connectedgames.tournament.domain.match.TournamentMatch;
import com.connectedgames.tournament.domain.match.TournamentMatchStatus;

import static com.connectedgames.tournament.domain.bracket.BracketFixtures.NOW;
import static com.connectedgames.tournament.domain.bracket.BracketFixtures.entrants;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

class RoundRobinTest {

    private static Supplier<TournamentMatchId> sequentialIds() {
        AtomicLong next = new AtomicLong();
        return () -> new TournamentMatchId(new UUID(0, next.incrementAndGet()));
    }

    private static List<TournamentMatch> create(int count, int legs) {
        return new RoundRobin(legs).createMatches(entrants(count), NOW, sequentialIds());
    }

    private static String pair(TournamentMatch match) {
        return match.red().id().value() + "/" + match.blue().id().value();
    }

    private static List<String> round(List<TournamentMatch> matches, int round) {
        return matches.stream().filter(match -> match.round() == round).map(RoundRobinTest::pair).toList();
    }

    static Stream<Arguments> sizes() {
        return Stream.of(2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 15, 16, 31, 32)
                .flatMap(count -> Stream.of(Arguments.of(count, 1), Arguments.of(count, 2)));
    }

    @Test
    void fourEntrantsPlayThreeRounds() {
        List<TournamentMatch> matches = create(4, 1);

        assertThat(round(matches, 1)).containsExactly("p1/p4", "p2/p3");
        assertThat(round(matches, 2)).containsExactly("p3/p1", "p4/p2");
        assertThat(round(matches, 3)).containsExactly("p1/p2", "p3/p4");
        assertThat(matches).hasSize(6);
    }

    @Test
    void threeEntrantsRestOneRoundEach() {
        List<TournamentMatch> matches = create(3, 1);

        assertThat(round(matches, 1)).containsExactly("p2/p3");
        assertThat(round(matches, 2)).containsExactly("p3/p1");
        assertThat(round(matches, 3)).containsExactly("p1/p2");
    }

    @Test
    void twoEntrantsPlayOnce() {
        List<TournamentMatch> matches = create(2, 1);

        assertThat(matches).hasSize(1);
        assertThat(pair(matches.get(0))).isEqualTo("p1/p2");
        assertThat(matches.get(0).round()).isEqualTo(1);
    }

    @Test
    void theReturnLegMirrorsTheFirstOne() {
        List<TournamentMatch> matches = create(4, 2);

        assertThat(round(matches, 4)).containsExactly("p4/p1", "p3/p2");
        assertThat(round(matches, 5)).containsExactly("p1/p3", "p2/p4");
        assertThat(round(matches, 6)).containsExactly("p2/p1", "p4/p3");
        assertThat(matches).hasSize(12);
    }

    @ParameterizedTest
    @MethodSource("sizes")
    void everyPairMeetsOncePerLeg(int count, int legs) {
        List<TournamentMatch> matches = create(count, legs);

        Map<Set<String>, Integer> meetings = new HashMap<>();
        for (TournamentMatch match : matches) {
            meetings.merge(Set.of(match.red().id().value(), match.blue().id().value()), 1, Integer::sum);
        }
        assertThat(matches).hasSize(legs * count * (count - 1) / 2);
        assertThat(meetings).hasSize(count * (count - 1) / 2);
        assertThat(meetings.values()).containsOnly(legs);
    }

    @ParameterizedTest
    @MethodSource("sizes")
    void nobodyPlaysTwiceInARound(int count, int legs) {
        List<TournamentMatch> matches = create(count, legs);

        int roundsPerLeg = count % 2 == 0 ? count - 1 : count;
        assertThat(matches.stream().mapToInt(TournamentMatch::round).distinct().sorted().boxed().toList())
                .isEqualTo(IntStream.rangeClosed(1, legs * roundsPerLeg).boxed().toList());
        for (int round = 1; round <= legs * roundsPerLeg; round++) {
            List<String> playing = new ArrayList<>();
            for (TournamentMatch match : matches) {
                if (match.round() == round) {
                    playing.add(match.red().id().value());
                    playing.add(match.blue().id().value());
                }
            }
            assertThat(playing).doesNotHaveDuplicates().hasSize(2 * (count / 2));
        }
    }

    @ParameterizedTest
    @MethodSource("sizes")
    void withAnOddCountEveryoneRestsOncePerLeg(int count, int legs) {
        if (count % 2 == 0) {
            return;
        }
        List<TournamentMatch> matches = create(count, legs);

        Map<String, Integer> played = new HashMap<>();
        for (TournamentMatch match : matches) {
            played.merge(match.red().id().value(), 1, Integer::sum);
            played.merge(match.blue().id().value(), 1, Integer::sum);
        }
        assertThat(played).hasSize(count);
        assertThat(played.values()).containsOnly(legs * (count - 1));
    }

    @ParameterizedTest
    @MethodSource("sizes")
    void theSidesAreBalanced(int count, int legs) {
        List<TournamentMatch> matches = create(count, legs);

        Map<String, Integer> balance = new HashMap<>();
        for (TournamentMatch match : matches) {
            balance.merge(match.red().id().value(), 1, Integer::sum);
            balance.merge(match.blue().id().value(), -1, Integer::sum);
        }
        for (int difference : balance.values()) {
            assertThat(Math.abs(difference)).isLessThanOrEqualTo(legs == 1 ? 1 : 0);
        }
    }

    @ParameterizedTest
    @MethodSource("sizes")
    void theReturnLegSwapsTheSidesOfEveryMatch(int count, int legs) {
        if (legs == 1) {
            return;
        }
        List<TournamentMatch> matches = create(count, legs);
        int half = matches.size() / 2;
        int roundsPerLeg = count % 2 == 0 ? count - 1 : count;

        for (int index = 0; index < half; index++) {
            TournamentMatch first = matches.get(index);
            TournamentMatch back = matches.get(half + index);
            assertThat(back.red()).isEqualTo(first.blue());
            assertThat(back.blue()).isEqualTo(first.red());
            assertThat(back.round()).isEqualTo(first.round() + roundsPerLeg);
            assertThat(back.slot()).isEqualTo(first.slot());
        }
    }

    @ParameterizedTest
    @MethodSource("sizes")
    void theSlotsCountTheMatchesOfARound(int count, int legs) {
        List<TournamentMatch> matches = create(count, legs);

        Map<Integer, List<Integer>> slots = new HashMap<>();
        for (TournamentMatch match : matches) {
            slots.computeIfAbsent(match.round(), round -> new ArrayList<>()).add(match.slot());
        }
        slots.values().forEach(each -> assertThat(each).isEqualTo(IntStream.range(0, each.size()).boxed().toList()));
    }

    @ParameterizedTest
    @MethodSource("sizes")
    void everyMatchIsReadyAndHasNoAdvance(int count, int legs) {
        for (TournamentMatch match : create(count, legs)) {
            assertThat(match.status()).isEqualTo(TournamentMatchStatus.READY);
            assertThat(match.thirdPlace()).isFalse();
            assertThat(match.winnerGoesTo()).isNull();
            assertThat(match.loserGoesTo()).isNull();
            assertThat(match.outcome()).isNull();
        }
    }

    @Test
    void theIdsAreTakenOnePerMatchInOrder() {
        AtomicInteger calls = new AtomicInteger();
        Supplier<TournamentMatchId> ids = () -> new TournamentMatchId(new UUID(0, calls.incrementAndGet()));

        List<TournamentMatch> matches = new RoundRobin(2).createMatches(entrants(5), NOW, ids);

        assertThat(calls.get()).isEqualTo(matches.size()).isEqualTo(20);
        for (int index = 0; index < matches.size(); index++) {
            assertThat(matches.get(index).id()).isEqualTo(new TournamentMatchId(new UUID(0, index + 1)));
        }
    }

    @Test
    void theSameEntrantsGiveTheSameMatches() {
        assertThat(create(7, 2)).isEqualTo(create(7, 2));
    }

    @Test
    void theFirstEntrantsComeFirst() {
        List<Entrant> entrants = entrants(6);

        List<TournamentMatch> matches = new RoundRobin(1).createMatches(entrants, NOW, sequentialIds());

        assertThat(matches.get(0).red()).isEqualTo(entrants.get(0));
        assertThat(matches.get(0).blue()).isEqualTo(entrants.get(5));
    }

    @Test
    void itIsARoundRobinKind() {
        assertThat(new RoundRobin(1).kind()).isEqualTo(BracketKind.ROUND_ROBIN);
        assertThat(new RoundRobin(2).legs()).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 3, -1})
    void legsAreOneOrTwo(int legs) {
        assertThatIllegalArgumentException().isThrownBy(() -> new RoundRobin(legs));
    }

    @Test
    void atLeastTwoEntrants() {
        assertThatIllegalArgumentException().isThrownBy(() -> create(1, 1));
        assertThatIllegalArgumentException().isThrownBy(() -> create(0, 1));
    }

    @Test
    void atMostThirtyTwoEntrants() {
        assertThat(create(32, 1)).hasSize(496);
        assertThatIllegalArgumentException().isThrownBy(() -> create(33, 1));
        assertThat(RoundRobin.MAX_ENTRANTS).isEqualTo(32);
    }

    @Test
    void aParticipantCannotBeTwiceInTheList() {
        List<Entrant> twice = new ArrayList<>(entrants(3));
        twice.add(twice.get(0));

        assertThatIllegalArgumentException()
                .isThrownBy(() -> new RoundRobin(1).createMatches(twice, NOW, sequentialIds()))
                .withMessageContaining("twice");
    }

    @Test
    void everythingIsRequired() {
        RoundRobin format = new RoundRobin(1);

        assertThatNullPointerException().isThrownBy(() -> format.createMatches(null, NOW, sequentialIds()));
        assertThatNullPointerException().isThrownBy(() -> format.createMatches(entrants(3), null, sequentialIds()));
        assertThatNullPointerException().isThrownBy(() -> format.createMatches(entrants(3), NOW, null));
    }

    @Test
    void theResultHasNoNullMatch() {
        Set<TournamentMatchId> ids = new HashSet<>();
        for (TournamentMatch match : create(9, 2)) {
            assertThat(match.red()).isNotNull();
            assertThat(match.blue()).isNotNull();
            assertThat(ids.add(match.id())).isTrue();
        }
        assertThat(Instant.now()).isNotNull();
    }
}
