package com.connectedgames.catalog.application;

import com.connectedgames.catalog.application.port.in.Caller;
import com.connectedgames.catalog.application.port.in.TableChanges;
import com.connectedgames.catalog.application.port.out.MatchUnavailableException;
import com.connectedgames.catalog.domain.gametype.GameMode;
import com.connectedgames.catalog.domain.gametype.GameType;
import com.connectedgames.catalog.domain.gametype.GameTypeId;
import com.connectedgames.catalog.domain.table.Table;
import com.connectedgames.catalog.domain.table.TableId;
import com.connectedgames.catalog.domain.table.TableStatus;
import com.connectedgames.catalog.domain.venue.Venue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static com.connectedgames.catalog.application.CatalogFixtures.foosball;
import static com.connectedgames.catalog.application.CatalogFixtures.table;
import static com.connectedgames.catalog.application.CatalogFixtures.venue;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ManageTablesUpdateServiceTest {

    private final InMemoryVenueRepository venues = new InMemoryVenueRepository();
    private final InMemoryTableRepository tables = new InMemoryTableRepository();
    private final InMemoryGameTypeRepository gameTypes = new InMemoryGameTypeRepository();
    private final FakeLiveMatches liveMatches = new FakeLiveMatches();
    private final ManageTablesService service =
            new ManageTablesService(venues, tables, gameTypes, liveMatches, UUID::randomUUID, new Random());

    private final Venue belvedere = venue("Bar Belvedere", "Roma");
    private final GameType foosball = foosball();
    private final GameType solo = new GameType(new GameTypeId(UUID.randomUUID()), "Calciobalilla 1 contro 1",
            GameMode.INDIVIDUAL, 1, 10);
    private final Table first = table(belvedere, foosball, "Calciobalilla verde - Tavolo 1", "belvedere-t1");
    private final Table busy = table(belvedere, foosball, "Calciobalilla verde - Tavolo 2", "belvedere-t2")
            .withStatus(TableStatus.OCCUPIED);
    private final Caller manager = new Caller(Set.of(belvedere.id()), false, false);

    @BeforeEach
    void setUp() {
        venues.add(belvedere);
        gameTypes.add(foosball);
        gameTypes.add(solo);
        tables.add(first);
        tables.add(busy);
    }

    private static TableChanges name(String name) {
        return new TableChanges(Optional.of(name), Optional.empty(), Optional.empty());
    }

    private static TableChanges gameType(GameTypeId gameTypeId) {
        return new TableChanges(Optional.empty(), Optional.of(gameTypeId), Optional.empty());
    }

    private static TableChanges status(TableStatus status) {
        return new TableChanges(Optional.empty(), Optional.empty(), Optional.of(status));
    }

    @Test
    void theManagerRenamesATable() {
        Table changed = service.update(manager, first.id(), name("Calciobalilla verde - Vetrina"));

        assertThat(changed.name()).isEqualTo("Calciobalilla verde - Vetrina");
        assertThat(changed.code()).isEqualTo(first.code());
        assertThat(tables.findByIdForUpdate(first.id())).contains(changed);
    }

    @Test
    void keepingTheSameNameIsNotAConflict() {
        assertThat(service.update(manager, first.id(), name(" Calciobalilla verde - Tavolo 1 ")).name())
                .isEqualTo(first.name());
    }

    @Test
    void aNameUsedByAnotherTableOfTheVenueIsAConflict() {
        assertThatThrownBy(() -> service.update(manager, first.id(), name(busy.name())))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void theManagerPutsATableInMaintenanceAndFreesABusyOne() {
        assertThat(service.update(manager, first.id(), status(TableStatus.MAINTENANCE)).status())
                .isEqualTo(TableStatus.MAINTENANCE);
        assertThat(service.update(manager, busy.id(), status(TableStatus.FREE)).status()).isEqualTo(TableStatus.FREE);
    }

    @Test
    void occupiedIsNotSetByHand() {
        assertThatThrownBy(() -> service.update(manager, first.id(), status(TableStatus.OCCUPIED)))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void theManagerChangesTheGameOfAFreeTable() {
        assertThat(service.update(manager, first.id(), gameType(solo.id())).gameTypeId()).isEqualTo(solo.id());
    }

    @Test
    void aTableInUseCannotChangeGame() {
        assertThatThrownBy(() -> service.update(manager, busy.id(), gameType(solo.id())))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void aGameTypeThatDoesNotExistIsABadRequest() {
        assertThatThrownBy(() -> service.update(manager, first.id(), gameType(new GameTypeId(UUID.randomUUID()))))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void aBlankNameOrNoChangeIsABadRequest() {
        assertThatThrownBy(() -> service.update(manager, first.id(), name(" ")))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> service.update(manager, first.id(),
                new TableChanges(Optional.empty(), Optional.empty(), Optional.empty())))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void theManagerOfAnotherVenueCannotChangeOrDelete() {
        Caller other = new Caller(Set.of(venue("Circolo Aurora", "Torino").id()), false, false);

        assertThatThrownBy(() -> service.update(other, first.id(), status(TableStatus.OFFLINE)))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.delete(other, first.id())).isInstanceOf(ForbiddenException.class);
        assertThat(tables.findByIdForUpdate(first.id())).contains(first);
    }

    @Test
    void aTableThatDoesNotExistIsNotFound() {
        TableId missing = new TableId(UUID.randomUUID());

        assertThatThrownBy(() -> service.update(manager, missing, status(TableStatus.FREE)))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.delete(manager, missing)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void theManagerDeletesAFreeTable() {
        service.delete(manager, first.id());

        assertThat(tables.findByIdForUpdate(first.id())).isEmpty();
    }

    @Test
    void aTableWithAMatchInProgressCannotBeDeletedOrChangeGame() {
        liveMatches.startOn(first.id());

        assertThatThrownBy(() -> service.delete(manager, first.id())).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.update(manager, first.id(), gameType(solo.id())))
                .isInstanceOf(ConflictException.class);
        assertThat(tables.findByIdForUpdate(first.id())).contains(first);
    }

    @Test
    void aTableWithAMatchInProgressCanStillBeRenamedOrPutOffline() {
        liveMatches.startOn(first.id());

        assertThat(service.update(manager, first.id(), name("Vetrina")).name()).isEqualTo("Vetrina");
        assertThat(service.update(manager, first.id(), status(TableStatus.OFFLINE)).status())
                .isEqualTo(TableStatus.OFFLINE);
        assertThat(liveMatches.wasAskedAbout(first.id())).isFalse();
    }

    @Test
    void whenMatchDoesNotAnswerNothingIsDeleted() {
        liveMatches.goDown();

        assertThatThrownBy(() -> service.delete(manager, first.id())).isInstanceOf(MatchUnavailableException.class);
        assertThat(tables.findByIdForUpdate(first.id())).contains(first);
    }

    @Test
    void aTableInUseCannotBeDeleted() {
        assertThatThrownBy(() -> service.delete(manager, busy.id())).isInstanceOf(ConflictException.class);
        assertThat(tables.findByIdForUpdate(busy.id())).isPresent();
    }
}
