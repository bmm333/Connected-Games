package com.connectedgames.catalog.adapters.in.web;

import java.util.Optional;
import java.util.UUID;

import com.connectedgames.catalog.application.InvalidRequestException;
import com.connectedgames.catalog.application.port.in.NewTable;
import com.connectedgames.catalog.application.port.in.TableChanges;
import com.connectedgames.catalog.domain.gametype.GameTypeId;
import com.connectedgames.catalog.domain.table.TableStatus;

import tools.jackson.databind.JsonNode;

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

    static TableChanges tableChanges(JsonNode body) {
        if (body == null || !body.isObject()) {
            throw new InvalidRequestException("The body must be an object");
        }
        TableChanges changes = new TableChanges(
                text(body, "name"),
                text(body, "gameTypeId").map(WebRequests::gameTypeId),
                text(body, "status").map(WebRequests::status));
        if (changes.isEmpty()) {
            throw new InvalidRequestException("At least one field to change is needed");
        }
        return changes;
    }

    private static Optional<String> text(JsonNode body, String field) {
        if (!body.has(field)) {
            return Optional.empty();
        }
        JsonNode value = body.get(field);
        if (value.isNull()) {
            throw new InvalidRequestException(field + " cannot be null");
        }
        if (!value.isString()) {
            throw new InvalidRequestException(field + " must be a string");
        }
        return Optional.of(value.asString());
    }

    private static GameTypeId gameTypeId(String value) {
        try {
            return new GameTypeId(UUID.fromString(value));
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException("gameTypeId must be a uuid");
        }
    }

    private static TableStatus status(String value) {
        try {
            return TableStatus.valueOf(value);
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException("status must be FREE, OFFLINE or MAINTENANCE");
        }
    }
}
