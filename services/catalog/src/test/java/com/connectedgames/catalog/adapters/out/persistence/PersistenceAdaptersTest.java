package com.connectedgames.catalog.adapters.out.persistence;

import com.connectedgames.catalog.TestcontainersConfiguration;
import com.connectedgames.catalog.domain.OrganizationId;
import com.connectedgames.catalog.domain.gametype.GameMode;
import com.connectedgames.catalog.domain.gametype.GameType;
import com.connectedgames.catalog.domain.gametype.GameTypeId;
import com.connectedgames.catalog.domain.gametype.Sensor;
import com.connectedgames.catalog.domain.gametype.SensorKind;
import com.connectedgames.catalog.domain.gametype.SensorList;
import com.connectedgames.catalog.domain.gametype.SensorSignal;
import com.connectedgames.catalog.domain.gametype.Side;
import com.connectedgames.catalog.domain.organization.Organization;
import com.connectedgames.catalog.domain.table.QrCode;
import com.connectedgames.catalog.domain.table.Table;
import com.connectedgames.catalog.domain.table.TableId;
import com.connectedgames.catalog.domain.table.TableStatus;
import com.connectedgames.catalog.domain.venue.Venue;
import com.connectedgames.catalog.domain.venue.VenueId;
import com.connectedgames.catalog.domain.venue.VenueType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Runs the adapters against a real PostgreSQL migrated by Flyway). */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, VenuePersistenceAdapter.class,
        GameTypePersistenceAdapter.class, TablePersistenceAdapter.class, SensorPersistenceAdapter.class,
        OrganizationPersistenceAdapter.class})
class PersistenceAdaptersTest {

    private static final UUID ORGANIZATION = UUID.randomUUID();
    private static final UUID BELVEDERE = UUID.randomUUID();
    private static final UUID AURORA = UUID.randomUUID();
    private static final UUID FOOSBALL = UUID.randomUUID();

    @Autowired VenuePersistenceAdapter venues;
    @Autowired GameTypePersistenceAdapter gameTypes;
    @Autowired TablePersistenceAdapter tables;
    @Autowired SensorPersistenceAdapter sensors;
    @Autowired OrganizationPersistenceAdapter organizations;
    @Autowired DataSource dataSource;

    @BeforeEach
    void insertRows() {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.update("INSERT INTO catalog.organization (id, name) VALUES (?, 'Gruppo Belvedere')", ORGANIZATION);
        jdbc.update("INSERT INTO catalog.venue VALUES (?, ?, 'Bar Belvedere', 'Via del Belvedere 12', 'Roma', 'PUBLIC')", BELVEDERE, ORGANIZATION);
        jdbc.update("INSERT INTO catalog.venue VALUES (?, ?, 'Circolo Aurora', 'Corso Aurora 5', 'Torino', 'PUBLIC')", AURORA, ORGANIZATION);
        jdbc.update("INSERT INTO catalog.game_type VALUES (?, 'Calciobalilla', 'TEAM', 2, 10)", FOOSBALL);
        jdbc.update("INSERT INTO catalog.game_table VALUES (?, ?, ?, 'Calciobalilla verde - Tavolo 2', 'belvedere-t2', 'OCCUPIED')", UUID.randomUUID(), BELVEDERE, FOOSBALL);
        jdbc.update("INSERT INTO catalog.game_table VALUES (?, ?, ?, 'Calciobalilla verde - Tavolo 1', 'belvedere-t1', 'FREE')", UUID.randomUUID(), BELVEDERE, FOOSBALL);
        jdbc.update("INSERT INTO catalog.game_table VALUES (?, ?, ?, 'Calciobalilla - Tavolo 1', 'aurora-t1', 'FREE')", UUID.randomUUID(), AURORA, FOOSBALL);
    }

    @Test
    void findsATableByItsQrCodeAndMapsEveryColumn() {
        Table table = tables.findByCode(new QrCode("belvedere-t2")).orElseThrow();

        assertThat(table.name()).isEqualTo("Calciobalilla verde - Tavolo 2");
        assertThat(table.venueId()).isEqualTo(new VenueId(BELVEDERE));
        assertThat(table.gameTypeId()).isEqualTo(new GameTypeId(FOOSBALL));
        assertThat(table.status()).isEqualTo(TableStatus.OCCUPIED);
    }

    @Test
    void unknownQrCodeIsEmpty() {
        assertThat(tables.findByCode(new QrCode("unknowncode"))).isEmpty();
    }

    @Test
    void listsOnlyTheTablesOfOneVenueSortedByName() {
        assertThat(tables.findByVenue(new VenueId(BELVEDERE)))
                .extracting(Table::name)
                .containsExactly("Calciobalilla verde - Tavolo 1", "Calciobalilla verde - Tavolo 2");
    }

    @Test
    void savesANewTable() {
        Table table = new Table(new TableId(UUID.randomUUID()), new VenueId(BELVEDERE), "Calciobalilla verde - Tavolo 5",
                new QrCode("k3v9x2m8q1w7"), new GameTypeId(FOOSBALL), TableStatus.FREE);

        tables.save(table);

        assertThat(tables.findByCode(table.code())).contains(table);
        assertThat(tables.existsByVenueAndName(new VenueId(BELVEDERE), "Calciobalilla verde - Tavolo 5")).isTrue();
        assertThat(tables.existsByVenueAndName(new VenueId(AURORA), "Calciobalilla verde - Tavolo 5")).isFalse();
    }

    @Test
    void savesTheChangesOfATableAndDeletesIt() {
        Table table = tables.findByCode(new QrCode("belvedere-t1")).orElseThrow();
        Table changed = table.renamed("Calciobalilla verde - Vetrina").withStatus(TableStatus.MAINTENANCE);

        tables.save(changed);

        assertThat(tables.findByIdForUpdate(table.id())).contains(changed);
        tables.delete(table.id());
        assertThat(tables.findByIdForUpdate(table.id())).isEmpty();
        assertThat(tables.findByVenue(new VenueId(BELVEDERE))).hasSize(1);
    }

    @Test
    void twoTablesOfAVenueCannotHaveTheSameName() {
        Table twin = new Table(new TableId(UUID.randomUUID()), new VenueId(BELVEDERE), "Calciobalilla verde - Tavolo 1",
                new QrCode("k3v9x2m8q1w7"), new GameTypeId(FOOSBALL), TableStatus.FREE);

        assertThatThrownBy(() -> tables.save(twin)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void savesChangesAndDeletesAGameTypeWithItsSensors() {
        GameType tournament = new GameType(new GameTypeId(UUID.randomUUID()), "Calciobalilla da torneo",
                GameMode.TEAM, 2, 7);
        gameTypes.save(tournament);
        sensors.replace(tournament.id(), new SensorList(List.of(
                new Sensor("Gol rosso", SensorKind.IR, SensorSignal.SCORE, Side.RED))));

        GameType changed = new GameType(tournament.id(), "Calciobalilla 1 contro 1", GameMode.INDIVIDUAL, 1, 5);
        gameTypes.save(changed);

        assertThat(gameTypes.findByIdForUpdate(tournament.id())).contains(changed);
        assertThat(gameTypes.existsByName("Calciobalilla 1 contro 1")).isTrue();
        assertThat(gameTypes.existsByName("Calciobalilla da torneo")).isFalse();
        gameTypes.delete(tournament.id());
        assertThat(gameTypes.findById(tournament.id())).isEmpty();
        assertThat(sensors.findByGameType(tournament.id())).isEmpty();
    }

    @Test
    void twoGameTypesCannotHaveTheSameName() {
        GameType twin = new GameType(new GameTypeId(UUID.randomUUID()), "Calciobalilla", GameMode.TEAM, 2, 10);

        assertThatThrownBy(() -> gameTypes.save(twin)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void replacingTheSensorsKeepsTheNewOrderOnly() {
        GameTypeId foosball = new GameTypeId(FOOSBALL);
        Sensor red = new Sensor("Gol rosso", SensorKind.IR, SensorSignal.SCORE, Side.RED);
        Sensor blue = new Sensor("Gol blu", SensorKind.IR, SensorSignal.SCORE, Side.BLUE);
        Sensor start = new Sensor("Avvio", SensorKind.EMULATED, SensorSignal.START, null);

        sensors.replace(foosball, new SensorList(List.of(red, blue)));
        sensors.replace(foosball, new SensorList(List.of(start, blue, red)));

        assertThat(sensors.findByGameType(foosball)).containsExactly(start, blue, red);
    }

    @Test
    void knowsWhetherTablesUseAGameType() {
        assertThat(tables.existsByGameType(new GameTypeId(FOOSBALL))).isTrue();
        assertThat(tables.existsByGameType(new GameTypeId(UUID.randomUUID()))).isFalse();
    }

    @Test
    void savesAndRenamesAnOrganization() {
        Organization aurora = new Organization(new OrganizationId(UUID.randomUUID()), "Circolo Aurora APS");
        organizations.save(aurora);
        organizations.save(new Organization(aurora.id(), "Aurora APS"));

        assertThat(organizations.findByIdForUpdate(aurora.id())).contains(new Organization(aurora.id(), "Aurora APS"));
        assertThat(organizations.findAll()).extracting(Organization::name).containsExactly("Aurora APS", "Gruppo Belvedere");
    }

    @Test
    void savesChangesAndDeletesAVenue() {
        Venue venue = new Venue(new VenueId(UUID.randomUUID()), new OrganizationId(ORGANIZATION), "Bar Nuovo",
                "Via Nuova 3", "Roma", VenueType.PRIVATE);
        venues.save(venue);
        Venue moved = new Venue(venue.id(), venue.organizationId(), "Bar Nuovo", "Via Vecchia 1", "Frascati",
                VenueType.PUBLIC);
        venues.save(moved);

        assertThat(venues.findByIdForUpdate(venue.id())).contains(moved);
        assertThat(tables.existsByVenue(venue.id())).isFalse();
        assertThat(tables.existsByVenue(new VenueId(BELVEDERE))).isTrue();
        venues.delete(venue.id());
        assertThat(venues.findById(venue.id())).isEmpty();
    }

    @Test
    void filtersVenuesByCityIgnoringCase() {
        assertThat(venues.findAll(Optional.of("roma"), Optional.empty())).extracting(Venue::name).containsExactly("Bar Belvedere");
        assertThat(venues.findAll(Optional.empty(), Optional.empty())).extracting(Venue::name).containsExactly("Bar Belvedere", "Circolo Aurora");
    }

    @Test
    void filtersVenuesByOrganizationAlsoWithTheCity() {
        UUID other = UUID.randomUUID();
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.update("INSERT INTO catalog.organization (id, name) VALUES (?, 'Circolo Aurora APS')", other);
        jdbc.update("INSERT INTO catalog.venue VALUES (?, ?, 'Aurora Roma', 'Via Aurelia 7', 'Roma', 'PUBLIC')", UUID.randomUUID(), other);
        OrganizationId belvedere = new OrganizationId(ORGANIZATION);

        assertThat(venues.findAll(Optional.empty(), Optional.of(belvedere))).extracting(Venue::name)
                .containsExactly("Bar Belvedere", "Circolo Aurora");
        assertThat(venues.findAll(Optional.of("ROMA"), Optional.of(belvedere))).extracting(Venue::name)
                .containsExactly("Bar Belvedere");
        assertThat(venues.findAll(Optional.of("roma"), Optional.of(new OrganizationId(other)))).extracting(Venue::name)
                .containsExactly("Aurora Roma");
        assertThat(venues.findAll(Optional.empty(), Optional.of(new OrganizationId(UUID.randomUUID())))).isEmpty();
    }

    @Test
    void mapsAVenue() {
        Venue venue = venues.findById(new VenueId(BELVEDERE)).orElseThrow();

        assertThat(venue.city()).isEqualTo("Roma");
        assertThat(venue.type()).isEqualTo(VenueType.PUBLIC);
    }

    @Test
    void mapsAGameType() {
        GameType gameType = gameTypes.findById(new GameTypeId(FOOSBALL)).orElseThrow();

        assertThat(gameType.mode()).isEqualTo(GameMode.TEAM);
        assertThat(gameType.participantsPerSide()).isEqualTo(2);
        assertThat(gameType.pointsToWin()).isEqualTo(10);
        assertThat(gameTypes.findAll()).extracting(GameType::name).containsExactly("Calciobalilla");
    }
}
