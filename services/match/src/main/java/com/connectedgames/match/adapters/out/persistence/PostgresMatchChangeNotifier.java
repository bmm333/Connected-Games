package com.connectedgames.match.adapters.out.persistence;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.connectedgames.match.application.port.out.MatchChangeNotifier;
import com.connectedgames.match.domain.MatchId;
import com.connectedgames.match.domain.TableId;

@Component
public class PostgresMatchChangeNotifier implements MatchChangeNotifier {
    public static final String CHANNEL = "match_changed";
    private final JdbcTemplate jdbc;

    PostgresMatchChangeNotifier(JdbcTemplate jdbc){
        this.jdbc=jdbc;
    }
    @Override
    public void matchChanged(TableId tableId,MatchId matchId)
    {
        jdbc.query("select pg_notify(?,?)", row->{ },CHANNEL, tableId.value()+" " +matchId.value());
    }
}
