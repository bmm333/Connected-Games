package com.connectedgames.match.domain.match;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.match.domain.MatchId;
import com.connectedgames.match.domain.TableId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TableActivityTest {

    private static final Instant T0 = Instant.parse("2026-12-30T20:00:00Z");

    private static TableActivity at(String tableId, Instant lastEventAt) {
        return new TableActivity(new TableId(UUID.fromString(tableId)), lastEventAt, null);
    }

    @Test
    void aTableWithoutMatchInProgressHasNoCurrentMatch() {
        assertThat(at("00000000-0000-4000-8000-000000000001", T0).currentMatchId()).isNull();
    }

    @Test
    void keepsTheMatchInProgress() {
        MatchId match = new MatchId(UUID.randomUUID());

        assertThat(new TableActivity(new TableId(UUID.randomUUID()), T0, match).currentMatchId()).isEqualTo(match);
    }

    @Test
    void anActivityHasATableAndATime() {
        assertThatThrownBy(() -> new TableActivity(null, T0, null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new TableActivity(new TableId(UUID.randomUUID()), null, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void theMostRecentTableComesFirstThenByTable() {
        TableActivity old = at("00000000-0000-4000-8000-000000000001", T0);
        TableActivity recentHigh = at("f0000000-0000-4000-8000-000000000001", T0.plusSeconds(60));
        TableActivity recentLow = at("00000000-0000-4000-8000-000000000002", T0.plusSeconds(60));

        assertThat(List.of(old, recentHigh, recentLow).stream().sorted(TableActivity.MOST_RECENT_FIRST))
                .containsExactly(recentLow, recentHigh, old);
    }
}
