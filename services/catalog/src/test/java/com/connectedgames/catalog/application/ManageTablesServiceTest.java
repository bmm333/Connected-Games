package com.connectedgames.catalog.application;

import com.connectedgames.catalog.application.port.in.Caller;
import com.connectedgames.catalog.application.port.in.NewTable;
import com.connectedgames.catalog.domain.gametype.GameType;
import com.connectedgames.catalog.domain.gametype.GameTypeId;
import com.connectedgames.catalog.domain.table.QrCode;
import com.connectedgames.catalog.domain.table.Table;
import com.connectedgames.catalog.domain.table.TableStatus;
import com.connectedgames.catalog.domain.venue.Venue;
import com.connectedgames.catalog.domain.venue.VenueId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.random.RandomGenerator;

import static com.connectedgames.catalog.application.CatalogFixtures.foosball;
import static com.connectedgames.catalog.application.CatalogFixtures.table;
import static com.connectedgames.catalog.application.CatalogFixtures.venue;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ManageTablesServiceTest {

    private static final UUID NEW_ID = UUID.randomUUID();

    private final InMemoryVenueRepository venues = new InMemoryVenueRepository();
    private final InMemoryTableRepository tables = new InMemoryTableRepository();
    private final InMemoryGameTypeRepository gameTypes = new InMemoryGameTypeRepository();

    private final Venue belvedere = venue("Bar Belvedere", "Roma");
    private final Venue aurora = venue("Circolo Aurora", "Torino");
    private final GameType foosball = foosball();
    private final Caller manager = new Caller(Set.of(belvedere.id()), false, false);

    @BeforeEach
    void setUp() {
        venues.add(belvedere);
        venues.add(aurora);
        gameTypes.add(foosball);
        tables.add(table(belvedere, foosball, "Calciobalilla verde - Tavolo 1", "belvedere-t1"));
    }

    private ManageTablesService service(RandomGenerator random) {
        return new ManageTablesService(venues, tables, gameTypes, new FakeLiveMatches(), () -> NEW_ID, random);
    }

    private Table create(Caller caller, VenueId venueId, String name) {
        return service(new Random()).create(caller, venueId, new NewTable(name, foosball.id()));
    }

    @Test
    void theManagerAddsAFreeTableWithANewCode() {
        Table table = create(manager, belvedere.id(), "Calciobalilla verde - Tavolo 5");

        assertThat(table.id().value()).isEqualTo(NEW_ID);
        assertThat(table.venueId()).isEqualTo(belvedere.id());
        assertThat(table.gameTypeId()).isEqualTo(foosball.id());
        assertThat(table.status()).isEqualTo(TableStatus.FREE);
        assertThat(table.code().value()).matches("[a-z0-9]{12}");
        assertThat(tables.findByCode(table.code())).contains(table);
    }

    @Test
    void theManagerOfAnotherVenueIsRefused() {
        assertThatThrownBy(() -> create(manager, aurora.id(), "Calciobalilla - Tavolo 2"))
                .isInstanceOf(ForbiddenException.class);
        assertThat(tables.findByVenue(aurora.id())).isEmpty();
    }

    @Test
    void aGameAdminOrAPlatformAdminIsNotAManager() {
        assertThatThrownBy(() -> create(new Caller(Set.of(), true, true), belvedere.id(), "Tavolo 5"))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void aVenueThatDoesNotExistIsNotFound() {
        VenueId missing = new VenueId(UUID.randomUUID());

        assertThatThrownBy(() -> create(new Caller(Set.of(missing), false, false), missing, "Tavolo 1"))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void aGameTypeThatDoesNotExistIsABadRequest() {
        NewTable request = new NewTable("Tavolo 5", new GameTypeId(UUID.randomUUID()));

        assertThatThrownBy(() -> service(new Random()).create(manager, belvedere.id(), request))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void aNameTheTableRefusesIsABadRequest() {
        assertThatThrownBy(() -> create(manager, belvedere.id(), " ")).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> create(manager, belvedere.id(), "x".repeat(61)))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void spacesAroundTheNameDoNotMakeItNew() {
        assertThatThrownBy(() -> create(manager, belvedere.id(), " Calciobalilla verde - Tavolo 1 "))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void aNameAlreadyUsedInTheVenueIsAConflict() {
        assertThatThrownBy(() -> create(manager, belvedere.id(), "Calciobalilla verde - Tavolo 1"))
                .isInstanceOf(ConflictException.class);
        assertThat(tables.findByVenue(belvedere.id())).hasSize(1);
    }

    @Test
    void theSameNameIsFreeInAnotherVenue() {
        Caller auroraManager = new Caller(Set.of(aurora.id()), false, false);

        assertThat(create(auroraManager, aurora.id(), "Calciobalilla verde - Tavolo 1").venueId()).isEqualTo(aurora.id());
    }

    @Test
    void aCodeAlreadyTakenIsDrawnAgain() {
        QrCode taken = QrCode.random(new Random(7));
        tables.add(table(aurora, foosball, "Calciobalilla - Tavolo 1", taken.value()));

        Table table = service(new Random(7)).create(manager, belvedere.id(), new NewTable("Tavolo 5", foosball.id()));

        assertThat(table.code()).isNotEqualTo(taken);
    }
}
