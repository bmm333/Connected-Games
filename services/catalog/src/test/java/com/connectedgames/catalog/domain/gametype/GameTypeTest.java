package com.connectedgames.catalog.domain.gametype;

import org.junit.jupiter.api.Test;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNoException;

class GameTypeTest {

    private final GameTypeId id = new GameTypeId(UUID.randomUUID());

    @Test
    void unGiocoASquadrePuoAvereDuePartecipantiPerLato() {
        assertThatNoException().isThrownBy(() ->
                new GameType(id, "Calciobalilla", GameMode.TEAM, 2, 10));
    }

    @Test
    void theNameIsStrippedShortAndPrintable() {
        assertThat(new GameType(id, " Calciobalilla ", GameMode.TEAM, 2, 10).name()).isEqualTo("Calciobalilla");
        assertThatIllegalArgumentException().isThrownBy(() -> new GameType(id, "x".repeat(61), GameMode.TEAM, 2, 10));
        assertThatIllegalArgumentException().isThrownBy(() -> new GameType(id, "Calcio\tbalilla", GameMode.TEAM, 2, 10));
    }

    @Test
    void unGiocoIndividualeNonPuoAverePiuDiUnPartecipantePerLato() {
        assertThatIllegalArgumentException().isThrownBy(() ->
                new GameType(id, "Chess", GameMode.INDIVIDUAL, 2, 1));
    }
}
