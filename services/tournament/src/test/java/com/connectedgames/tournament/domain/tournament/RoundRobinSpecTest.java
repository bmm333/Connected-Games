package com.connectedgames.tournament.domain.tournament;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.connectedgames.tournament.domain.bracket.BracketKind;
import com.connectedgames.tournament.domain.format.RoundRobin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class RoundRobinSpecTest {

    @Test
    void theParticipantsAreShuffled() {
        assertThat(new RoundRobinSpec(1).seeding()).isEqualTo(Seeding.RANDOM);
    }

    @Test
    void theFormatHasTheLegs() {
        assertThat(new RoundRobinSpec(2).format()).isEqualTo(new RoundRobin(2));
        assertThat(new RoundRobinSpec(1).format().kind()).isEqualTo(BracketKind.ROUND_ROBIN);
        assertThat(new RoundRobinSpec(2).legs()).isEqualTo(2);
    }

    @Test
    void thereAreAtMostThirtyTwoParticipants() {
        assertThat(new RoundRobinSpec(1).maxParticipants()).isEqualTo(32);
    }

    @Test
    void aSingleEliminationAllowsMore() {
        assertThat(new SingleEliminationSpec(Seeding.MANUAL, false).maxParticipants()).isEqualTo(128);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 3, -2})
    void legsAreOneOrTwo(int legs) {
        assertThatIllegalArgumentException().isThrownBy(() -> new RoundRobinSpec(legs));
    }

    @Test
    void twoSpecsWithTheSameLegsAreEqual() {
        assertThat(new RoundRobinSpec(2)).isEqualTo(new RoundRobinSpec(2)).isNotEqualTo(new RoundRobinSpec(1));
    }
}
