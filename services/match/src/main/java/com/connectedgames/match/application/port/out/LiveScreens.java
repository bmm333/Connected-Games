package com.connectedgames.match.application.port.out;

import com.connectedgames.match.domain.MatchId;
import com.connectedgames.match.domain.TableId;

public interface LiveScreens {

    void show(TableId tableId,MatchId matchId);
    void refresh();
}
