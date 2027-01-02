package com.connectedgames.match.domain.seat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JoinCodeTest {

    @ParameterizedTest
    @ValueSource(ints = {1, 64})
    void aCodeOf1To64CharactersIsKeptAsItIs(int length) {
        assertThat(new JoinCode("k".repeat(length)).value()).hasSize(length);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {""})
    void aMissingCodeIsRefused(String value) {
        assertThatThrownBy(() -> new JoinCode(value)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aCodeOf65CharactersIsRefused() {
        assertThatThrownBy(() -> new JoinCode("k".repeat(65)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("1 to 64");
    }
}
