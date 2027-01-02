package com.connectedgames.catalog.domain.table;

import com.connectedgames.catalog.domain.gametype.GameTypeId;
import com.connectedgames.catalog.domain.venue.VenueId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class TableTest {

    private Table tableWith(String name, TableStatus status) {
        return new Table(new TableId(UUID.randomUUID()), new VenueId(UUID.randomUUID()), name,
                new QrCode("tavolo2belvedere"), new GameTypeId(UUID.randomUUID()), status);
    }

    @Test
    void rejectsBlankName() {
        assertThatIllegalArgumentException().isThrownBy(() -> tableWith("  ", TableStatus.FREE));
    }

    @Test
    void stripsTheSpacesAroundTheName() {
        assertThat(tableWith("  Tavolo 5 ", TableStatus.FREE).name()).isEqualTo("Tavolo 5");
    }

    @Test
    void rejectsANameLongerThanSixtyCharacters() {
        assertThat(tableWith("x".repeat(60), TableStatus.FREE).name()).hasSize(60);
        assertThatIllegalArgumentException().isThrownBy(() -> tableWith("x".repeat(61), TableStatus.FREE));
    }

    @Test
    void rejectsControlCharactersInTheName() {
        assertThatIllegalArgumentException().isThrownBy(() -> tableWith("Tavolo\u00005", TableStatus.FREE));
    }

    @Test
    void changesKeepTheOtherFields() {
        Table table = tableWith("Tavolo 1", TableStatus.FREE);
        GameTypeId other = new GameTypeId(UUID.randomUUID());

        Table changed = table.renamed("Tavolo 9").withGameType(other).withStatus(TableStatus.OFFLINE);

        assertThat(changed.id()).isEqualTo(table.id());
        assertThat(changed.code()).isEqualTo(table.code());
        assertThat(changed.venueId()).isEqualTo(table.venueId());
        assertThat(changed.name()).isEqualTo("Tavolo 9");
        assertThat(changed.gameTypeId()).isEqualTo(other);
        assertThat(changed.status()).isEqualTo(TableStatus.OFFLINE);
        assertThat(table.name()).isEqualTo("Tavolo 1");
    }

    @Test
    void onlyAnOccupiedTableIsInUse() {
        assertThat(tableWith("Tavolo 1", TableStatus.OCCUPIED).isInUse()).isTrue();
        assertThat(tableWith("Tavolo 1", TableStatus.MAINTENANCE).isInUse()).isFalse();
    }

    @Test
    void isAvailableOnlyWhenFree() {
        assertThat(tableWith("Calciobalilla verde - Tavolo 2", TableStatus.FREE).isAvailable()).isTrue();
    }

    @ParameterizedTest
    @EnumSource(value = TableStatus.class, names = "FREE", mode = EnumSource.Mode.EXCLUDE)
    void isNotAvailableInAnyOtherStatus(TableStatus status) {
        assertThat(tableWith("Calciobalilla verde - Tavolo 2", status).isAvailable()).isFalse();
    }
}
