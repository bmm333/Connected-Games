package com.connectedgames.catalog.adapters.in.web;

import java.util.UUID;

import com.connectedgames.catalog.application.InvalidRequestException;
import com.connectedgames.catalog.application.port.in.NewTable;
import com.connectedgames.catalog.domain.gametype.GameTypeId;

final class WebRequests {

    private WebRequests() {
    }

    record NewTableRequest(String name, UUID gameTypeId) {

        NewTable toDomain() {
            if (gameTypeId == null) {
                throw new InvalidRequestException("gameTypeId is mandatory");
            }
            return new NewTable(name, new GameTypeId(gameTypeId));
        }
    }
}
