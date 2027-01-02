package com.connectedgames.catalog.application.port.out;

import com.connectedgames.catalog.domain.table.TableId;

public interface LiveMatches {

    boolean isPlaying(TableId tableId);
}
