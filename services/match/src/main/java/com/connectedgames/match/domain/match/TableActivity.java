package com.connectedgames.match.domain.match;

import java.time.Instant;
import java.util.Comparator;
import java.util.Objects;

import com.connectedgames.match.domain.MatchId;
import com.connectedgames.match.domain.TableId;

public record TableActivity(TableId tableId, Instant lastEventAt, MatchId currentMatchId) {

    public static final Comparator<TableActivity> MOST_RECENT_FIRST = Comparator
            .comparing(TableActivity::lastEventAt).reversed()
            .thenComparing(activity -> activity.tableId().value().toString());

    public TableActivity {
        Objects.requireNonNull(tableId, "tableId");
        Objects.requireNonNull(lastEventAt, "lastEventAt");
    }
}
