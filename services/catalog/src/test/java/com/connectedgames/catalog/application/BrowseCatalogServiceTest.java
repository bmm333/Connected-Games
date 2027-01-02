package com.connectedgames.catalog.application;

import com.connectedgames.catalog.domain.OrganizationId;
import com.connectedgames.catalog.domain.gametype.GameType;
import com.connectedgames.catalog.domain.gametype.GameTypeId;
import com.connectedgames.catalog.domain.gametype.Sensor;
import com.connectedgames.catalog.domain.gametype.SensorKind;
import com.connectedgames.catalog.domain.gametype.SensorList;
import com.connectedgames.catalog.domain.gametype.SensorSignal;
import com.connectedgames.catalog.domain.gametype.Side;
import com.connectedgames.catalog.domain.organization.Organization;
import com.connectedgames.catalog.domain.table.Table;
import com.connectedgames.catalog.domain.venue.Venue;
import com.connectedgames.catalog.domain.venue.VenueId;
import com.connectedgames.catalog.domain.venue.VenueType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.connectedgames.catalog.application.CatalogFixtures.foosball;
import static com.connectedgames.catalog.application.CatalogFixtures.table;
import static com.connectedgames.catalog.application.CatalogFixtures.venue;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BrowseCatalogServiceTest {

    private final InMemoryVenueRepository venues = new InMemoryVenueRepository();
    private final InMemoryTableRepository tables = new InMemoryTableRepository();
    private final InMemoryGameTypeRepository gameTypes = new InMemoryGameTypeRepository();
    private final InMemorySensorRepository sensors = new InMemorySensorRepository();
    private final InMemoryOrganizationRepository organizations = new InMemoryOrganizationRepository();
    private final BrowseCatalogService service = new BrowseCatalogService(venues, tables, gameTypes, sensors, organizations);

    private final Venue belvedere = venue("Bar Belvedere", "Roma");
    private final Venue aurora = venue("Circolo Aurora", "Torino");
    private final GameType foosball = foosball();
    private final Table belvedereTable = table(belvedere, foosball, "Calciobalilla verde - Tavolo 2", "tavolo2belvedere");
    private final Table auroraTable = table(aurora, foosball, "Calciobalilla - Tavolo 1", "tavolo1aurora");

    @BeforeEach
    void setUp() {
        venues.add(belvedere);
        venues.add(aurora);
        gameTypes.add(foosball);
        tables.add(belvedereTable);
        tables.add(auroraTable);
    }

    @Test
    void listsAllVenuesWithoutAFilter() {
        assertThat(service.listVenues(Optional.empty(), Optional.empty())).containsExactlyInAnyOrder(belvedere, aurora);
    }

    @Test
    void filtersVenuesByCityIgnoringCase() {
        assertThat(service.listVenues(Optional.of("roma"), Optional.empty())).containsExactly(belvedere);
    }

    @Test
    void filtersVenuesByOrganizationAndByBothFilters() {
        Venue trastevere = new Venue(new VenueId(UUID.randomUUID()), belvedere.organizationId(),
                "Bar Belvedere Trastevere", "Via della Lungaretta 20", "Roma", VenueType.PUBLIC);
        Venue ostia = new Venue(new VenueId(UUID.randomUUID()), belvedere.organizationId(),
                "Bar Belvedere Ostia", "Lungomare 3", "Ostia", VenueType.PUBLIC);
        venues.add(trastevere);
        venues.add(ostia);

        assertThat(service.listVenues(Optional.empty(), Optional.of(belvedere.organizationId())))
                .containsExactlyInAnyOrder(belvedere, trastevere, ostia);
        assertThat(service.listVenues(Optional.of("roma"), Optional.of(belvedere.organizationId())))
                .containsExactlyInAnyOrder(belvedere, trastevere);
        assertThat(service.listVenues(Optional.of("Torino"), Optional.of(belvedere.organizationId()))).isEmpty();
        assertThat(service.listVenues(Optional.empty(), Optional.of(new OrganizationId(UUID.randomUUID())))).isEmpty();
    }

    @Test
    void getsAnExistingVenue() {
        assertThat(service.getVenue(belvedere.id())).isEqualTo(belvedere);
    }

    @Test
    void unknownVenueIsNotFound() {
        VenueId unknown = new VenueId(UUID.randomUUID());

        assertThatThrownBy(() -> service.getVenue(unknown)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void listsOnlyTheTablesOfTheRequestedVenue() {
        assertThat(service.listTables(belvedere.id())).containsExactly(belvedereTable);
    }

    @Test
    void tablesOfAnUnknownVenueAreNotFoundRatherThanAnEmptyList() {
        VenueId unknown = new VenueId(UUID.randomUUID());

        assertThatThrownBy(() -> service.listTables(unknown)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void listsTheOrganizations() {
        Organization group = new Organization(belvedere.organizationId(), "Gruppo Belvedere");
        organizations.save(group);

        assertThat(service.listOrganizations()).containsExactly(group);
    }

    @Test
    void listsGameTypes() {
        assertThat(service.listGameTypes()).containsExactly(foosball);
    }

    @Test
    void listsTheSensorsOfAGameTypeInTheirOrder() {
        Sensor red = new Sensor("Gol rosso", SensorKind.IR, SensorSignal.SCORE, Side.RED);
        Sensor blue = new Sensor("Gol blu", SensorKind.IR, SensorSignal.SCORE, Side.BLUE);
        sensors.replace(foosball.id(), new SensorList(List.of(red, blue)));

        assertThat(service.listSensors(foosball.id())).containsExactly(red, blue);
    }

    @Test
    void sensorsOfAnUnknownGameTypeAreNotFound() {
        GameTypeId unknown = new GameTypeId(UUID.randomUUID());

        assertThatThrownBy(() -> service.listSensors(unknown)).isInstanceOf(NotFoundException.class);
    }
}
