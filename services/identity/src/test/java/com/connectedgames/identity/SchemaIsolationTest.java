package com.connectedgames.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * ADR006 implementation for each service pair
 */
@Testcontainers
class SchemaIsolationTest {

    private static final List<String> SERVICES = List.of("identity", "catalog", "match", "tournament", "stats");
    private static final String DENIED = "42501"; // denied is 42501 in sqlslate so we check for code not for text which can change
    private static final Path INIT_SCRIPT = Path.of("..", "..", "infra", "docker", "postgres", "init",
            "01-service-schemas.sh").toAbsolutePath().normalize();
    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse("postgres:18.6"))
            // The script of the repository
            // Mode 755 the entrypoint of the image runs exe
            .withCopyFileToContainer(MountableFile.forHostPath(INIT_SCRIPT, 0755),
                    "/docker-entrypoint-initdb.d/01-service-schemas.sh")
            .withEnv(passwords());

    private static Map<String, String> passwords() {
        Map<String, String> variables = new HashMap<>();
        for (String service : SERVICES) {
            variables.put(service.toUpperCase() + "_DB_PASSWORD", password(service));
        }
        return variables;
    }

    private static String password(String service) {
        return "pw-" + service;
    }

    private static Connection connect(String service) throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), service, password(service));
    }

    private static void run(String service, String sql) throws SQLException {
        try (Connection connection = connect(service); Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private static String first(String service, String sql) throws SQLException {
        try (Connection connection = connect(service);
                Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery(sql)) {
            return rows.next() ? rows.getString(1) : null;
        }
    }

    @BeforeAll
    static void everyServiceCreatesItsTable() throws SQLException {
        for (String service : SERVICES) {
            run(service, "create table " + service + ".note (id int primary key)");
            run(service, "insert into " + service + ".note values (1)");
        }
    }
    @Test
    void everyServiceWorksInItsOwnSchema() throws SQLException {
        for (String service : SERVICES) {
            assertThat(first(service, "select count(*) from " + service + ".note")).isEqualTo("1");
            run(service, "insert into " + service + ".note values (2)");
            run(service, "create table " + service + ".extra (id int)");
            run(service, "drop table " + service + ".extra");
        }
    }

    // 5 services x 4 others x 4 statements: read, write, create and drop.
    static Stream<Arguments> attemptsOnAnotherSchema() {
        List<Arguments> attempts = new ArrayList<>();
        for (String from : SERVICES) {
            for (String to : SERVICES) {
                if (from.equals(to)) {
                    continue;
                }
                attempts.add(Arguments.of(from, to, "select * from " + to + ".note"));
                attempts.add(Arguments.of(from, to, "insert into " + to + ".note values (99)"));
                attempts.add(Arguments.of(from, to, "create table " + to + ".stolen (id int)"));
                attempts.add(Arguments.of(from, to, "drop table " + to + ".note"));
            }
        }
        return attempts.stream();
    }

    @ParameterizedTest(name = "{0} cannot: {2}")
    @MethodSource("attemptsOnAnotherSchema")
    void aServiceHasNoPermissionOnTheSchemaOfAnother(String from, String to, String sql) {
        assertThatThrownBy(() -> run(from, sql))
                .isInstanceOfSatisfying(SQLException.class, error -> {
                    assertThat(error.getSQLState()).isEqualTo(DENIED);
                    assertThat(error.getMessage()).contains("permission denied for schema " + to);
                });
    }

    @Test
    void theRefusedStatementsChangedNothing() throws SQLException {
        for (String service : SERVICES) {
            assertThat(first(service, "select count(*) from " + service + ".note")).isIn("1", "2");
            assertThat(first(service, "select count(*) from information_schema.tables where table_name = 'stolen'"))
                    .isEqualTo("0");
        }
    }

    @Test
    void noServiceCanLeaveATableInThePublicSchema() {
        for (String service : SERVICES) {
            assertThatThrownBy(() -> run(service, "create table public.loose (id int)"))
                    .isInstanceOfSatisfying(SQLException.class,
                            error -> assertThat(error.getSQLState()).isEqualTo(DENIED));
        }
    }

    @Test
    void everyServiceStartsInItsOwnSchema() throws SQLException {
        for (String service : SERVICES) {
            assertThat(first(service, "select current_schema()")).isEqualTo(service);
            assertThat(first(service, "show search_path")).isEqualTo(service);
        }
    }

    // The tables of another service are not listed,information_schema shows only what the user can use.
    @Test
    void aServiceDoesNotSeeTheTablesOfTheOthers() throws SQLException {
        for (String service : SERVICES) {
            assertThat(first(service, "select string_agg(table_schema, ',') from information_schema.tables "
                    + "where table_name = 'note'")).isEqualTo(service);
        }
    }
}
