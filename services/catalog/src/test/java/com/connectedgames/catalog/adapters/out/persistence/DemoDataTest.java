package com.connectedgames.catalog.adapters.out.persistence;

import com.connectedgames.catalog.TestcontainersConfiguration;
import com.connectedgames.catalog.domain.OrganizationId;
import com.connectedgames.catalog.domain.gametype.GameTypeId;
import com.connectedgames.catalog.domain.gametype.Sensor;
import com.connectedgames.catalog.domain.gametype.SensorKind;
import com.connectedgames.catalog.domain.gametype.SensorList;
import com.connectedgames.catalog.domain.gametype.SensorSignal;
import com.connectedgames.catalog.domain.gametype.Side;
import com.connectedgames.catalog.domain.venue.VenueId;
import com.connectedgames.catalog.domain.table.Table;
import com.connectedgames.catalog.domain.table.TableStatus;
import com.connectedgames.catalog.domain.venue.Venue;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = "spring.flyway.locations=classpath:db/migration,classpath:db/demo")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, TablePersistenceAdapter.class, SensorPersistenceAdapter.class,
        VenuePersistenceAdapter.class})
class DemoDataTest {

    private static final GameTypeId FOOSBALL = new GameTypeId(UUID.fromString("c0000000-0000-4000-8000-000000000001"));
    private static final VenueId BELVEDERE = new VenueId(UUID.fromString("b0000000-0000-4000-8000-000000000001"));
    private static final VenueId TRASTEVERE = new VenueId(UUID.fromString("b0000000-0000-4000-8000-000000000003"));
    private static final OrganizationId GRUPPO_BELVEDERE =
            new OrganizationId(UUID.fromString("a0000000-0000-4000-8000-000000000001"));

    @Autowired DataSource dataSource;
    @Autowired TablePersistenceAdapter tables;
    @Autowired SensorPersistenceAdapter sensors;
    @Autowired VenuePersistenceAdapter venues;

    private void runTheDemoScriptAgain() throws SQLException {
        Connection connection = DataSourceUtils.getConnection(dataSource);
        try (Statement statement = connection.createStatement()) {
            statement.execute("SET search_path TO catalog");
        }
        ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/demo/R__demo_data.sql"));
    }

    @Test
    void foosballHasItsTwoGoalSensors() {
        assertThat(sensors.findByGameType(FOOSBALL)).extracting(Sensor::name).containsExactly("Gol rosso", "Gol blu");
    }

    @Test
    void gruppoBelvedereHasTwoBarsInRomeWithAFoosballTableEach() {
        assertThat(venues.findAll(Optional.of("Roma"), Optional.of(GRUPPO_BELVEDERE))).extracting(Venue::name)
                .containsExactly("Bar Belvedere", "Bar Belvedere Trastevere");
        assertThat(tables.findByVenue(TRASTEVERE)).singleElement().satisfies(table -> {
            assertThat(table.code().value()).isEqualTo("trastevere-t1");
            assertThat(table.gameTypeId()).isEqualTo(FOOSBALL);
            assertThat(table.status()).isEqualTo(TableStatus.FREE);
        });
    }

    @Test
    void runningAgainKeepsWhatTheAdministratorsChanged() throws SQLException {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        Sensor camera = new Sensor("gol blu", SensorKind.CAMERA, SensorSignal.SCORE, Side.BLUE);
        sensors.replace(FOOSBALL, new SensorList(List.of(camera)));
        jdbc.update("DELETE FROM catalog.game_table WHERE id = 'd0000000-0000-4000-8000-000000000001'");
        jdbc.update("INSERT INTO catalog.game_table VALUES (?, ?, ?, 'Calciobalilla verde - Tavolo 1', 'k3v9x2m8q1w7', 'FREE')",
                UUID.randomUUID(), BELVEDERE.value(), FOOSBALL.value());

        runTheDemoScriptAgain();

        assertThat(sensors.findByGameType(FOOSBALL)).containsExactly(camera);
        assertThat(tables.findByVenue(BELVEDERE)).extracting(table -> table.code().value())
                .contains("k3v9x2m8q1w7").doesNotContain("belvedere-t1");
    }

    @Test
    void runningAgainAfterTheDemoGameTypeIsGoneDoesNotFail() throws SQLException {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.update("DELETE FROM catalog.game_table");
        jdbc.update("DELETE FROM catalog.game_type WHERE id = ?", FOOSBALL.value());
        jdbc.update("INSERT INTO catalog.game_type VALUES (?, 'Calciobalilla', 'TEAM', 2, 7)", UUID.randomUUID());

        runTheDemoScriptAgain();

        assertThat(tables.findByVenue(BELVEDERE)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM catalog.game_type_sensor", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT points_to_win FROM catalog.game_type WHERE name = 'Calciobalilla'",
                Integer.class)).isEqualTo(7);
    }

    @Test
    void runningAgainDoesNotBringBackADeletedVenue() throws SQLException {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.update("DELETE FROM catalog.game_table WHERE venue_id = ?", BELVEDERE.value());
        jdbc.update("DELETE FROM catalog.venue WHERE id = ?", BELVEDERE.value());

        runTheDemoScriptAgain();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM catalog.venue WHERE id = ?", Integer.class,
                BELVEDERE.value())).isZero();
        assertThat(tables.findByVenue(BELVEDERE)).isEmpty();
    }

    @Test
    void runningAgainOnAnUntouchedDatabaseChangesNothing() throws SQLException {
        List<Table> before = tables.findByVenue(BELVEDERE);

        runTheDemoScriptAgain();

        assertThat(tables.findByVenue(BELVEDERE)).containsExactlyElementsOf(before);
        assertThat(sensors.findByGameType(FOOSBALL)).hasSize(2);
    }
}
