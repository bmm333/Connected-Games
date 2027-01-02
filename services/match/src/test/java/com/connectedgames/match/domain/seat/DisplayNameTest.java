package com.connectedgames.match.domain.seat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DisplayNameTest {

    @Test
    void theSpacesAroundTheNameAreRemoved() {
        assertThat(new DisplayName("  Anna  ").value()).isEqualTo("Anna");
    }

    @Test
    void fortyCharactersAreAllowed() {
        assertThat(new DisplayName(" " + "a".repeat(40) + " ").value()).hasSize(40);
    }

    @Test
    void lettersOutsideTheBasicPlaneCountAsOneCharacterEach() {
        String name = "\uD83C\uDFD3".repeat(40);

        assertThat(new DisplayName(name).value()).isEqualTo(name);
    }

    @Test
    void fortyOneCharactersAreTooMany() {
        assertThatThrownBy(() -> new DisplayName("a".repeat(41)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("1 to 40");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "\t\n"})
    void anEmptyNameIsRefused(String value) {
        assertThatThrownBy(() -> new DisplayName(value)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"An\u0000na", "An\nna", "An\u001Bna", "An\u007Fna", "An\u0085na"})
    void aNameWithControlCharactersIsRefused(String value) {
        assertThatThrownBy(() -> new DisplayName(value))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("control characters");
    }
}
