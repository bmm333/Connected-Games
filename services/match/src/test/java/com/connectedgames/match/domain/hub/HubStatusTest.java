package com.connectedgames.match.domain.hub;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.connectedgames.match.domain.TableId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HubStatusTest {

    private static final TableId TABLE = new TableId(UUID.randomUUID());

    @Test
    void keepsWhatTheHubSaid() {
        HubStatus status = new HubStatus("1.4.0", List.of(TABLE), 3, true);

        assertThat(status.version()).isEqualTo("1.4.0");
        assertThat(status.tables()).containsExactly(TABLE);
        assertThat(status.pendingEvents()).isEqualTo(3);
        assertThat(status.localBroker()).isTrue();
    }

    @Test
    void theTablesCannotChangeAfterwards() {
        List<TableId> tables = new ArrayList<>(List.of(TABLE));
        HubStatus status = new HubStatus("1.4.0", tables, 0, true);

        tables.add(new TableId(UUID.randomUUID()));

        assertThat(status.tables()).containsExactly(TABLE);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "")
    void aHubHasAVersion(String version) {
        assertThatThrownBy(() -> new HubStatus(version, List.of(), 0, true))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theVersionHasAtMost64Characters() {
        assertThat(new HubStatus("é".repeat(64), List.of(), 0, true).version()).hasSize(64);
        assertThatThrownBy(() -> new HubStatus("v".repeat(65), List.of(), 0, true))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aHubHasAtMost64Tables() {
        assertThat(new HubStatus("1", Collections.nCopies(64, TABLE), 0, true).tables()).hasSize(64);
        assertThatThrownBy(() -> new HubStatus("1", Collections.nCopies(65, TABLE), 0, true))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theTablesAreAListOfIds() {
        List<TableId> withNull = new ArrayList<>();
        withNull.add(null);

        assertThatThrownBy(() -> new HubStatus("1", null, 0, true)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new HubStatus("1", withNull, 0, true)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theBacklogCannotBeNegative() {
        assertThatThrownBy(() -> new HubStatus("1", List.of(), -1, true)).isInstanceOf(IllegalArgumentException.class);
    }
}
