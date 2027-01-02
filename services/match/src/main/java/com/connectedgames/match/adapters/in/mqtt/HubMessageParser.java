package com.connectedgames.match.adapters.in.mqtt;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.connectedgames.match.application.port.in.SeatReply;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.hub.HubStatus;
import com.connectedgames.match.domain.seat.RefusalReason;
import com.connectedgames.match.domain.seat.SeatRequestId;

import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

final class HubMessageParser {

    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .build();
    private static final Set<String> REPLY_FIELDS = Set.of("commandId", "tableId", "outcome", "reason");
    private static final Set<String> PRESENCE_FIELDS = Set.of("online");
    private static final Set<String> STATUS_FIELDS = Set.of("version", "tables", "pendingEvents", "localBroker");
    private static final Set<RefusalReason> HUB_REASONS = Set.of(RefusalReason.BAD_CODE, RefusalReason.SIDE_TAKEN,
            RefusalReason.ALREADY_SEATED, RefusalReason.NOT_SEATED, RefusalReason.UNKNOWN_TABLE);

    private HubMessageParser() {
    }

    static VenueId venueOf(String topic, String leaf) {
        String[] parts = topic.split("/", -1);
        if (parts.length != 4 || !parts[0].equals("venues") || !parts[2].equals("hub") || !parts[3].equals(leaf)) {
            throw new IllegalArgumentException("Not a " + leaf + " topic: " + topic);
        }
        return new VenueId(uuid(parts[1], "venueId"));
    }

    static SeatReply reply(String json) {
        JsonNode body = object(json, REPLY_FIELDS);
        SeatRequestId commandId = new SeatRequestId(uuid(text(body, "commandId"), "commandId"));
        TableId tableId = new TableId(uuid(text(body, "tableId"), "tableId"));
        String outcome = text(body, "outcome");
        return switch (outcome) {
            case "ACCEPTED" -> {
                if (body.has("reason")) {
                    throw new IllegalArgumentException("An accepted reply has no reason");
                }
                yield new SeatReply.Accepted(commandId, tableId);
            }
            case "REFUSED" -> new SeatReply.Refused(commandId, tableId, reason(text(body, "reason")));
            default -> throw new IllegalArgumentException("outcome must be ACCEPTED or REFUSED");
        };
    }

    static boolean online(String json) {
        if (json.isEmpty()) {
            return false;
        }
        JsonNode value = object(json, PRESENCE_FIELDS).get("online");
        if (value == null || !value.isBoolean()) {
            throw new IllegalArgumentException("online must be a boolean");
        }
        return value.booleanValue();
    }

    static HubStatus status(String json) {
        JsonNode body = object(json, STATUS_FIELDS);
        JsonNode tables = body.get("tables");
        if (tables == null || !tables.isArray()) {
            throw new IllegalArgumentException("tables must be an array");
        }
        List<TableId> tableIds = new ArrayList<>();
        for (JsonNode table : tables) {
            if (!table.isString()) {
                throw new IllegalArgumentException("tables must hold uuids");
            }
            tableIds.add(new TableId(uuid(table.asString(), "tables")));
        }
        JsonNode pending = body.get("pendingEvents");
        if (pending == null || !pending.isIntegralNumber() || !pending.canConvertToLong()) {
            throw new IllegalArgumentException("pendingEvents must be an integer");
        }
        return new HubStatus(text(body, "version"), tableIds, pending.longValue(), bool(body, "localBroker"));
    }

    private static JsonNode object(String json, Set<String> fields) {
        JsonNode body;
        try {
            body = JSON.readTree(json);
        } catch (JacksonException e) {
            throw new IllegalArgumentException("Not JSON: " + e.getOriginalMessage());
        }
        if (body == null || !body.isObject()) {
            throw new IllegalArgumentException("The message must be an object");
        }
        for (String field : body.propertyNames()) {
            if (!fields.contains(field)) {
                throw new IllegalArgumentException(field + " is not a field of the message");
            }
        }
        return body;
    }

    private static String text(JsonNode body, String field) {
        JsonNode value = body.get(field);
        if (value == null || !value.isString()) {
            throw new IllegalArgumentException(field + " must be a string");
        }
        return value.asString();
    }

    private static boolean bool(JsonNode body, String field) {
        JsonNode value = body.get(field);
        if (value == null || !value.isBoolean()) {
            throw new IllegalArgumentException(field + " must be a boolean");
        }
        return value.booleanValue();
    }

    private static UUID uuid(String value, String field) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(field + " must be a uuid");
        }
    }

    private static RefusalReason reason(String value) {
        return HUB_REASONS.stream().filter(reason -> reason.name().equals(value)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("reason must be one of " + HUB_REASONS));
    }
}
