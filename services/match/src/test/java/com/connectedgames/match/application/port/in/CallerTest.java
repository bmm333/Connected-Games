package com.connectedgames.match.application.port.in;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.connectedgames.match.domain.PlayerId;

import static org.assertj.core.api.Assertions.assertThat;

class CallerTest {

    @ParameterizedTest
    @ValueSource(strings = {"GUEST", "USER"})
    void aGuestOrAUserWithAPlayerIdIsThatPlayer(String kind) {
        assertThat(new Caller(kind, "player-1").player()).contains(new PlayerId("player-1"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"DEVICE", "guest", "ADMIN", ""})
    void anyOtherKindIsNoPlayer(String kind) {
        assertThat(new Caller(kind, "player-1").player()).isEmpty();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void withoutPlayerIdThereIsNoPlayer(String playerId) {
        assertThat(new Caller("USER", playerId).player()).isEmpty();
    }

    @Test
    void aPlayerIdTooLongIsNoPlayer() {
        assertThat(new Caller("USER", "p".repeat(65)).player()).isEmpty();
    }
}
