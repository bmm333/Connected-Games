package com.connectedgames.catalog.adapters.in.web;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.connectedgames.catalog.application.InvalidRequestException;
import com.connectedgames.catalog.application.port.in.GameTypeChanges;
import com.connectedgames.catalog.application.port.in.NewGameType;
import com.connectedgames.catalog.application.port.in.NewTable;
import com.connectedgames.catalog.application.port.in.TableChanges;
import com.connectedgames.catalog.domain.gametype.GameMode;
import com.connectedgames.catalog.domain.gametype.GameTypeId;
import com.connectedgames.catalog.domain.gametype.Sensor;
import com.connectedgames.catalog.domain.gametype.SensorKind;
import com.connectedgames.catalog.domain.gametype.SensorSignal;
import com.connectedgames.catalog.domain.gametype.Side;
import com.connectedgames.catalog.domain.table.TableStatus;

import tools.jackson.databind.JsonNode;

final class WebRequests {

    private static final Set<String> TABLE_CHANGES = Set.of("name", "gameTypeId", "status");
    private static final Set<String> GAME_TYPE_CHANGES = Set.of("name", "pointsToWin");

    private WebRequests() {
    }

    static NewTable newTable(JsonNode body) {
        requireObject(body);
        return new NewTable(required(text(body, "name"), "name"),
                gameTypeId(required(text(body, "gameTypeId"), "gameTypeId")));
    }

    static TableChanges tableChanges(JsonNode body) {
        requireObject(body);
        onlyFields(body, TABLE_CHANGES);
        TableChanges changes = new TableChanges(
                text(body, "name"),
                text(body, "gameTypeId").map(WebRequests::gameTypeId),
                text(body, "status").map(value -> constant(TableStatus.class, "status", value)));
        if (changes.isEmpty()) {
            throw new InvalidRequestException("At least one field to change is needed");
        }
        return changes;
    }

    static NewGameType newGameType(JsonNode body) {
        requireObject(body);
        return new NewGameType(required(text(body, "name"), "name"),
                constant(GameMode.class, "mode", required(text(body, "mode"), "mode")),
                required(integer(body, "participantsPerSide"), "participantsPerSide"),
                required(integer(body, "pointsToWin"), "pointsToWin"));
    }

    static GameTypeChanges gameTypeChanges(JsonNode body) {
        requireObject(body);
        if (body.has("mode") || body.has("participantsPerSide")) {
            throw new InvalidRequestException(
                    "The mode and the participants per side of a game type do not change: create a new game type");
        }
        onlyFields(body, GAME_TYPE_CHANGES);
        GameTypeChanges changes = new GameTypeChanges(text(body, "name"), integer(body, "pointsToWin"));
        if (changes.isEmpty()) {
            throw new InvalidRequestException("At least one field to change is needed");
        }
        return changes;
    }

    static List<Sensor> sensors(JsonNode body) {
        requireObject(body);
        JsonNode list = body.get("sensors");
        if (list == null || !list.isArray()) {
            throw new InvalidRequestException("sensors must be a list");
        }
        List<Sensor> sensors = new ArrayList<>();
        for (JsonNode sensor : list) {
            sensors.add(sensor(sensor));
        }
        return sensors;
    }

    private static Sensor sensor(JsonNode sensor) {
        if (sensor == null || !sensor.isObject()) {
            throw new InvalidRequestException("Every sensor must be an object");
        }
        String name = required(text(sensor, "name"), "name");
        SensorKind kind = constant(SensorKind.class, "kind", required(text(sensor, "kind"), "kind"));
        SensorSignal signal = constant(SensorSignal.class, "signal", required(text(sensor, "signal"), "signal"));
        Side side = text(sensor, "side").map(value -> constant(Side.class, "side", value)).orElse(null);
        try {
            return new Sensor(name, kind, signal, side);
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException(e.getMessage());
        }
    }

    private static void requireObject(JsonNode body) {
        if (body == null || !body.isObject()) {
            throw new InvalidRequestException("The body must be an object");
        }
    }

    private static void onlyFields(JsonNode body, Set<String> allowed) {
        for (String field : body.propertyNames()) {
            if (!allowed.contains(field)) {
                throw new InvalidRequestException(field + " cannot be changed");
            }
        }
    }

    private static <T> T required(Optional<T> value, String field) {
        return value.orElseThrow(() -> new InvalidRequestException(field + " is mandatory"));
    }

    private static Optional<Integer> integer(JsonNode body, String field) {
        if (!body.has(field)) {
            return Optional.empty();
        }
        JsonNode value = body.get(field);
        if (value.isNull()) {
            throw new InvalidRequestException(field + " cannot be null");
        }
        if (!value.isIntegralNumber() || !value.canConvertToInt()) {
            throw new InvalidRequestException(field + " must be an integer");
        }
        return Optional.of(value.intValue());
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

    private static <E extends Enum<E>> E constant(Class<E> type, String field, String value) {
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException(field + " must be one of " + Arrays.toString(type.getEnumConstants()));
        }
    }
}
