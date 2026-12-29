package com.connectedgames.match.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlayerIdTest {

    @Test
    void anIdOfUpTo64CharactersIsKept() {
        assertThat(new PlayerId("p".repeat(64)).value()).hasSize(64);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void aMissingOrBlankIdIsRefused(String value) {
        assertThatThrownBy(() -> new PlayerId(value)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anIdLongerThan64CharactersIsRefused() {
        assertThatThrownBy(() -> new PlayerId("p".repeat(65))).isInstanceOf(IllegalArgumentException.class);
    }
}
