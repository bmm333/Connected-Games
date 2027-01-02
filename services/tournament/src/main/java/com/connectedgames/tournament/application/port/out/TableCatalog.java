package com.connectedgames.tournament.application.port.out;

import java.util.Optional;

import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.TableId;
import com.connectedgames.tournament.domain.VenueId;

public interface TableCatalog {

    Optional<GameTypeId> gameTypeOf(VenueId venue, TableId table);
}
