package com.connectedgames.catalog.application;

import com.connectedgames.catalog.application.port.out.LiveMatches;
import com.connectedgames.catalog.application.port.out.MatchUnavailableException;
import com.connectedgames.catalog.domain.table.TableId;

import java.util.HashSet;
import java.util.Set;

class FakeLiveMatches implements LiveMatches {

    private final Set<TableId> playing = new HashSet<>();
    private final Set<TableId> asked = new HashSet<>();
    private boolean down;

    void startOn(TableId tableId) {
        playing.add(tableId);
    }

    void goDown() {
        down = true;
    }

    boolean wasAskedAbout(TableId tableId) {
        return asked.contains(tableId);
    }

    @Override
    public boolean isPlaying(TableId tableId) {
        asked.add(tableId);
        if (down) {
            throw new MatchUnavailableException("The match service does not answer", null);
        }
        return playing.contains(tableId);
    }
}
