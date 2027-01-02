package com.connectedgames.match.adapters.out.persistence;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.connectedgames.match.application.port.out.HubStateRepository;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.hub.HubState;
import com.connectedgames.match.domain.hub.HubStatus;

@Component
class HubStatePersistenceAdapter implements HubStateRepository {

    private static final String COLUMNS =
            "venue_id, online, since, last_status_at, version, tables, pending_events, local_broker";

    private final JdbcClient jdbc;

    HubStatePersistenceAdapter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void recordPresence(VenueId venueId, boolean online, Instant at) {
        jdbc.sql("""
                        INSERT INTO hub_state (venue_id, online, since) VALUES (:venueId, :online, :at)
                        ON CONFLICT (venue_id) DO UPDATE SET online = excluded.online, since = excluded.since
                        WHERE hub_state.online <> excluded.online""")
                .param("venueId", venueId.value())
                .param("online", online)
                .param("at", timestamp(at))
                .update();
    }

    @Override
    public void recordStatus(VenueId venueId, HubStatus status, Instant at) {
        jdbc.sql("""
                        INSERT INTO hub_state (venue_id, online, since, last_status_at, version, tables, pending_events,
                                               local_broker)
                        VALUES (:venueId, false, :at, :at, :version, cast(:tables AS uuid[]), :pendingEvents,
                                :localBroker)
                        ON CONFLICT (venue_id) DO UPDATE SET last_status_at = excluded.last_status_at,
                            version = excluded.version, tables = excluded.tables,
                            pending_events = excluded.pending_events, local_broker = excluded.local_broker
                        WHERE hub_state.last_status_at IS NULL OR hub_state.last_status_at <= excluded.last_status_at""")
                .param("venueId", venueId.value())
                .param("at", timestamp(at))
                .param("version", status.version())
                .param("tables", arrayOf(status.tables()))
                .param("pendingEvents", status.pendingEvents())
                .param("localBroker", status.localBroker())
                .update();
    }

    @Override
    public Optional<HubState> findByVenue(VenueId venueId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM hub_state WHERE venue_id = :venueId")
                .param("venueId", venueId.value())
                .query((rs, row) -> stateOf(rs))
                .optional();
    }

    @Override
    public List<HubState> findAll() {
        return jdbc.sql("SELECT " + COLUMNS + " FROM hub_state ORDER BY online, venue_id")
                .query((rs, row) -> stateOf(rs))
                .list();
    }

    private static HubState stateOf(ResultSet rs) throws SQLException {
        Instant lastStatusAt = instant(rs, "last_status_at");
        HubStatus status = lastStatusAt == null ? null : new HubStatus(rs.getString("version"),
                tablesOf(rs.getArray("tables")), rs.getLong("pending_events"), rs.getBoolean("local_broker"));
        return new HubState(new VenueId(rs.getObject("venue_id", UUID.class)), rs.getBoolean("online"),
                instant(rs, "since"), lastStatusAt, status);
    }

    private static List<TableId> tablesOf(Array array) throws SQLException {
        return Arrays.stream((UUID[]) array.getArray()).map(TableId::new).toList();
    }

    private static String arrayOf(List<TableId> tables) {
        return tables.stream().map(table -> table.value().toString()).collect(Collectors.joining(",", "{", "}"));
    }

    private static OffsetDateTime timestamp(Instant at) {
        return at.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
