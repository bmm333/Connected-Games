package com.connectedgames.match.adapters.in.web;

import java.util.Arrays;
import java.util.Set;
import java.util.UUID;

import com.connectedgames.match.application.InvalidRequestException;
import com.connectedgames.match.application.port.in.TakeSeat;
import com.connectedgames.match.domain.Side;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;

import tools.jackson.databind.JsonNode;

final class SeatRequests {

    private static final Set<String> FIELDS = Set.of("venueId", "side", "joinCode", "displayName");

    private SeatRequests() {
    }

    static TakeSeat takeSeat(TableId tableId, JsonNode body) {
        if (body == null || !body.isObject()) {
            throw new InvalidRequestException("The body must be an object");
        }
        for (String field : body.propertyNames()) {
            if (!FIELDS.contains(field)) {
                throw new InvalidRequestException(field + " is not a field of a seat request");
            }
        }
        return new TakeSeat(new VenueId(uuid(text(body, "venueId"), "venueId")), tableId,
                side(text(body, "side")), text(body, "joinCode"), text(body, "displayName"));
    }

    private static String text(JsonNode body, String field) {
        JsonNode value = body.get(field);
        if (value == null) {
            throw new InvalidRequestException(field + " is mandatory");
        }
        if (!value.isString()) {
            throw new InvalidRequestException(field + " must be a string");
        }
        return value.asString();
    }

    private static UUID uuid(String value, String field) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException(field + " must be a uuid");
        }
    }

    private static Side side(String value) {
        return Arrays.stream(Side.values()).filter(side -> side.name().equals(value)).findFirst()
                .orElseThrow(() -> new InvalidRequestException("side must be one of " + Arrays.toString(Side.values())));
    }
}
