package com.connectedgames.identity.adapters.out.persistence;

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
class DeviceLastSeenMigrationTest {

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse("postgres:18.6"));

    private static Flyway flywayUpTo(String target) {
        return Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .schemas("identity")
                .defaultSchema("identity")
                .locations("classpath:db/migration")
                .target(target)
                .load();
    }

    private static Connection connect() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    @Test
    void aDisplayPairedBeforeTheMigrationOrWithoutALastSeenWasLastSeenWhenItWasPaired() throws SQLException {
        flywayUpTo("4").migrate();
        try (Connection connection = connect(); Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    insert into identity.device (id, venue_id, organization_id, table_id, surface, paired_at)
                    values ('d0000000-0000-4000-8000-000000000001', gen_random_uuid(), gen_random_uuid(),
                            gen_random_uuid(), 'KIOSK', timestamptz '2026-11-18 20:00:00+00')""");
        }

        flywayUpTo("latest").migrate();

        try (Connection connection = connect(); Statement statement = connection.createStatement();
             ResultSet row = statement.executeQuery("""
                     select paired_at, last_seen_at from identity.device
                     where id = 'd0000000-0000-4000-8000-000000000001'""")) {
            assertThat(row.next()).isTrue();
            assertThat(row.getTimestamp("last_seen_at")).isEqualTo(row.getTimestamp("paired_at"));
        }
        try (Connection connection = connect(); Statement statement = connection.createStatement();
             ResultSet column = statement.executeQuery("""
                     select is_nullable, column_default from information_schema.columns
                     where table_schema = 'identity' and table_name = 'device' and column_name = 'last_seen_at'""")) {
            assertThat(column.next()).isTrue();
            assertThat(column.getString("is_nullable")).isEqualTo("NO");
            assertThat(column.getString("column_default")).isEqualTo("now()");
        }
        try (Connection connection = connect(); Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    insert into identity.device (id, venue_id, organization_id, table_id, surface, paired_at)
                    values ('d0000000-0000-4000-8000-000000000002', gen_random_uuid(), gen_random_uuid(),
                            gen_random_uuid(), 'KIOSK', now())""");
        }
        try (Connection connection = connect(); Statement statement = connection.createStatement();
             ResultSet row = statement.executeQuery("""
                     select paired_at, last_seen_at from identity.device
                     where id = 'd0000000-0000-4000-8000-000000000002'""")) {
            assertThat(row.next()).isTrue();
            assertThat(row.getTimestamp("last_seen_at")).isEqualTo(row.getTimestamp("paired_at"));
        }
    }
}
