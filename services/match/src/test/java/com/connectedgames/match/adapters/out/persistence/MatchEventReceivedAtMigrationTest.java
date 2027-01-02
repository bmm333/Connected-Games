package com.connectedgames.match.adapters.out.persistence;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
class MatchEventReceivedAtMigrationTest {

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse("postgres:18.6"));

    private static Flyway flywayUpTo(String target) {
        return Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .schemas("match")
                .defaultSchema("match")
                .locations("classpath:db/migration")
                .target(target)
                .load();
    }

    private static Connection connect() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    private static void insertAsTheOldCopy(String eventId, String occurredAt) throws SQLException {
        try (Connection connection = connect(); Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    insert into match.match_event (event_id, venue_id, table_id, match_id, seq, type, occurred_at,
                                                   payload)
                    values ('%s', gen_random_uuid(), gen_random_uuid(), gen_random_uuid(), 1, 'MatchStarted', %s,
                            '{}')""".formatted(eventId, occurredAt));
        }
    }

    private static void assertReceivedWhenItOccurred(String eventId) throws SQLException {
        try (Connection connection = connect(); Statement statement = connection.createStatement();
             ResultSet row = statement.executeQuery("""
                     select occurred_at, received_at from match.match_event where event_id = '%s'"""
                     .formatted(eventId))) {
            assertThat(row.next()).isTrue();
            assertThat(row.getTimestamp("received_at")).isEqualTo(row.getTimestamp("occurred_at"));
        }
    }

    @Test
    void anEventStoredBeforeTheMigrationOrByACopyThatDoesNotKnowTheColumnHasATimeOfArrival() throws SQLException {
        flywayUpTo("5").migrate();
        insertAsTheOldCopy("e0000000-0000-4000-8000-000000000001", "timestamptz '2026-11-18 20:00:00+00'");

        flywayUpTo("latest").migrate();

        assertReceivedWhenItOccurred("e0000000-0000-4000-8000-000000000001");
        try (Connection connection = connect(); Statement statement = connection.createStatement();
             ResultSet column = statement.executeQuery("""
                     select is_nullable, column_default from information_schema.columns
                     where table_schema = 'match' and table_name = 'match_event' and column_name = 'received_at'""")) {
            assertThat(column.next()).isTrue();
            assertThat(column.getString("is_nullable")).isEqualTo("NO");
            assertThat(column.getString("column_default")).isEqualTo("now()");
        }
        insertAsTheOldCopy("e0000000-0000-4000-8000-000000000002", "now()");
        assertReceivedWhenItOccurred("e0000000-0000-4000-8000-000000000002");
    }
}
