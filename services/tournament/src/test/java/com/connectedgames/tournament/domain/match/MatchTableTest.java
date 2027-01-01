package com.connectedgames.tournament.domain.match;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.tournament.domain.TableId;
import com.connectedgames.tournament.domain.VenueId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

class MatchTableTest {

    private static final VenueId VENUE = new VenueId(new UUID(5, 1));
    private static final VenueId OTHER_VENUE = new VenueId(new UUID(5, 2));
    private static final TableId TABLE = new TableId(new UUID(6, 1));
    private static final TableId OTHER_TABLE = new TableId(new UUID(6, 2));

    @Test
    void aTableIsATableOfAVenue() {
        MatchTable table = new MatchTable(VENUE, TABLE);

        assertThat(table.venueId()).isEqualTo(VENUE);
        assertThat(table.tableId()).isEqualTo(TABLE);
    }

    @Test
    void needsTheVenueAndTheTable() {
        assertThatNullPointerException().isThrownBy(() -> new MatchTable(null, TABLE));
        assertThatNullPointerException().isThrownBy(() -> new MatchTable(VENUE, null));
    }

    @Test
    void twoTablesAreTheSameOnlyWithTheSameVenueAndTheSameTable() {
        MatchTable table = new MatchTable(VENUE, TABLE);

        assertThat(table).isEqualTo(new MatchTable(new VenueId(new UUID(5, 1)), new TableId(new UUID(6, 1))));
        assertThat(table).isNotEqualTo(new MatchTable(OTHER_VENUE, TABLE));
        assertThat(table).isNotEqualTo(new MatchTable(VENUE, OTHER_TABLE));
    }
}
