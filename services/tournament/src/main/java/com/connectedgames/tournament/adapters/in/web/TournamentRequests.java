package com.connectedgames.tournament.adapters.in.web;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.connectedgames.tournament.application.port.in.Change;
import com.connectedgames.tournament.application.port.in.ManualResult;
import com.connectedgames.tournament.application.port.in.TournamentChanges;
import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.standing.ScoringPolicy;
import com.connectedgames.tournament.domain.standing.Tiebreaker;
import com.connectedgames.tournament.domain.tournament.FormatSpec;
import com.connectedgames.tournament.domain.tournament.Seeding;
import com.connectedgames.tournament.domain.tournament.SingleEliminationSpec;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

final class TournamentRequests {

    private TournamentRequests() {
    }

    record FormatRequest(String type, Seeding seeding, Boolean thirdPlaceMatch) {
        FormatSpec toDomain() {
            if (type == null) {
                throw new IllegalArgumentException("format.type is required");
            }
            return switch (type) {
                case "SINGLE_ELIMINATION" -> new SingleEliminationSpec(seeding == null ? Seeding.RANDOM : seeding,
                        Boolean.TRUE.equals(thirdPlaceMatch));
                default -> throw new IllegalArgumentException("The format " + type + " is not supported");
            };
        }
    }

    record ScoringRequest(BigDecimal win, BigDecimal draw, BigDecimal loss, List<Tiebreaker> tiebreakers) {
        ScoringPolicy toDomain() {
            ScoringPolicy defaults = ScoringPolicy.DEFAULT;
            return new ScoringPolicy(win == null ? defaults.win() : win, draw == null ? defaults.draw() : draw,
                    loss == null ? defaults.loss() : loss,
                    tiebreakers == null ? defaults.tiebreakers() : tiebreakers);
        }
    }

    record ManualResultRequest(Side winnerSide, Integer redScore, Integer blueScore) {
        ManualResult toDomain() {
            if (redScore == null || blueScore == null) {
                throw new IllegalArgumentException("redScore and blueScore are required");
            }
            return new ManualResult(winnerSide, redScore, blueScore);
        }
    }

    private record UpdateRequest(UUID venueId, UUID gameTypeId, String name, String description,
                                 FormatRequest format, ScoringRequest scoring, Integer minParticipants,
                                 Integer maxParticipants, Instant startsAt, Instant registrationClosesAt) {
    }

    static TournamentChanges changes(JsonMapper json, JsonNode body) {
        UpdateRequest request = read(json, body, UpdateRequest.class);
        TournamentChanges changes = new TournamentChanges(
                required(body, "gameTypeId", request.gameTypeId()).map(GameTypeId::new),
                required(body, "name", request.name()),
                required(body, "format", request.format()).map(FormatRequest::toDomain),
                required(body, "scoring", request.scoring()).map(ScoringRequest::toDomain),
                required(body, "minParticipants", request.minParticipants()),
                change(body, "venueId", request.venueId() == null ? null : new VenueId(request.venueId())),
                change(body, "description", request.description()),
                change(body, "maxParticipants", request.maxParticipants()),
                change(body, "startsAt", request.startsAt()),
                change(body, "registrationClosesAt", request.registrationClosesAt()));
        if (changes.equals(TournamentChanges.none())) {
            throw new IllegalArgumentException("At least one field to change is needed");
        }
        return changes;
    }

    static Integer seed(JsonNode body) {
        if (!body.isObject() || !body.has("seed")) {
            throw new IllegalArgumentException("seed is required");
        }
        JsonNode seed = body.get("seed");
        if (seed.isNull()) {
            return null;
        }
        if (!seed.isIntegralNumber() || !seed.canConvertToInt()) {
            throw new IllegalArgumentException("seed must be an integer or null");
        }
        return seed.intValue();
    }

    private static <T> T read(JsonMapper json, JsonNode body, Class<T> type) {
        if (!body.isObject()) {
            throw new IllegalArgumentException("The body must be an object");
        }
        try {
            return json.treeToValue(body, type);
        } catch (JacksonException e) {
            throw new IllegalArgumentException("The body is not valid");
        }
    }

    private static <T> Optional<T> required(JsonNode body, String field, T value) {
        if (body.has(field) && value == null) {
            throw new IllegalArgumentException(field + " cannot be null");
        }
        return Optional.ofNullable(value);
    }

    private static <T> Change<T> change(JsonNode body, String field, T value) {
        if (!body.has(field)) {
            return Change.keep();
        }
        return value == null ? Change.clear() : Change.to(value);
    }
}
