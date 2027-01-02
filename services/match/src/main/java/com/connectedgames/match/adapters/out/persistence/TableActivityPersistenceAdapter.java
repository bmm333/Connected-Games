package com.connectedgames.match.adapters.out.persistence;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.connectedgames.match.application.port.out.TableActivityRepository;
import com.connectedgames.match.domain.MatchId;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.match.TableActivity;

@Component
class TableActivityPersistenceAdapter implements TableActivityRepository {

    private final JdbcClient jdbc;

    TableActivityPersistenceAdapter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<TableActivity> findByVenue(VenueId venueId) {
        return jdbc.sql("""
                        SELECT e.table_id, e.last_event_at, m.id AS current_match_id
                        FROM (SELECT table_id, max(received_at) AS last_event_at
                              FROM match_event WHERE venue_id = :venueId GROUP BY table_id) e
                        LEFT JOIN LATERAL (SELECT id FROM match
                                           WHERE venue_id = :venueId AND table_id = e.table_id
                                             AND status = 'IN_PROGRESS'
                                           ORDER BY started_at DESC LIMIT 1) m ON true
                        ORDER BY e.last_event_at DESC, e.table_id""")
                .param("venueId", venueId.value())
                .query((rs, row) -> {
                    UUID current = rs.getObject("current_match_id", UUID.class);
                    return new TableActivity(new TableId(rs.getObject("table_id", UUID.class)),
                            rs.getObject("last_event_at", OffsetDateTime.class).toInstant(),
                            current == null ? null : new MatchId(current));
                })
                .list();
    }
}
