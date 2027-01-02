package com.connectedgames.tournament.adapters.in.web;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.connectedgames.tournament.application.port.in.Change;
import com.connectedgames.tournament.application.port.in.ManualResult;
import com.connectedgames.tournament.application.port.in.NewRegistration;
import com.connectedgames.tournament.application.port.in.NewTournament;
import com.connectedgames.tournament.application.port.in.TournamentChanges;
import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.PlayerId;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TableId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.match.MatchTable;
import com.connectedgames.tournament.domain.registration.Member;
import com.connectedgames.tournament.domain.standing.ScoringPolicy;
import com.connectedgames.tournament.domain.standing.Tiebreaker;
import com.connectedgames.tournament.domain.tournament.FormatSpec;
import com.connectedgames.tournament.domain.tournament.RoundRobinSpec;
import com.connectedgames.tournament.domain.tournament.Seeding;
import com.connectedgames.tournament.domain.tournament.SingleEliminationSpec;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

final class TournamentRequests {

    private TournamentRequests() {
    }

    record FormatRequest(String type, Seeding seeding, Boolean thirdPlaceMatch, Integer legs) {
        FormatSpec toDomain() {
            if (type == null) {
                throw new IllegalArgumentException("format.type is required");
            }
            return switch (type) {
                case "SINGLE_ELIMINATION" -> new SingleEliminationSpec(seeding == null ? Seeding.RANDOM : seeding,
                        Boolean.TRUE.equals(thirdPlaceMatch));
                case "ROUND_ROBIN" -> new RoundRobinSpec(legs == null ? 1 : legs);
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

    record CreateRequest(UUID organizationId, List<UUID> venueIds, UUID gameTypeId, String name,
                         String description, FormatRequest format, ScoringRequest scoring, Integer minParticipants,
                         Integer maxParticipants, Instant startsAt, Instant registrationClosesAt) {
        NewTournament toDomain() {
            if (organizationId == null || venueIds == null || gameTypeId == null || name == null || format == null) {
                throw new IllegalArgumentException(
                        "organizationId, venueIds, gameTypeId, name and format are required");
            }
            return new NewTournament(new OrganizationId(organizationId), venues(venueIds),
                    new GameTypeId(gameTypeId), name, description,
                    format.toDomain(), scoring == null ? ScoringPolicy.DEFAULT : scoring.toDomain(),
                    minParticipants == null ? 2 : minParticipants, maxParticipants, startsAt,
                    registrationClosesAt);
        }
    }

    record TableRequest(UUID venueId, UUID tableId) {
        MatchTable toDomain() {
            if (venueId == null || tableId == null) {
                throw new IllegalArgumentException("venueId and tableId are required");
            }
            return new MatchTable(new VenueId(venueId), new TableId(tableId));
        }
    }

    record MemberRequest(UUID playerId, String displayName) {
        Member toDomain() {
            if (playerId == null || displayName == null) {
                throw new IllegalArgumentException("A member needs playerId and displayName");
            }
            return new Member(new PlayerId(playerId), displayName);
        }
    }

    record RegistrationRequest(String displayName, List<MemberRequest> members) {
        NewRegistration toDomain() {
            if (displayName == null) {
                throw new IllegalArgumentException("displayName is required");
            }
            if (members != null && (members.isEmpty() || members.contains(null))) {
                throw new IllegalArgumentException("members needs at least one member");
            }
            return new NewRegistration(displayName,
                    members == null ? null : members.stream().map(MemberRequest::toDomain).toList());
        }
    }

    private record UpdateRequest(List<UUID> venueIds, UUID gameTypeId, String name, String description,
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
                required(body, "venueIds", request.venueIds()).map(TournamentRequests::venues),
                change(body, "description", request.description()),
                change(body, "maxParticipants", request.maxParticipants()),
                change(body, "startsAt", request.startsAt()),
                change(body, "registrationClosesAt", request.registrationClosesAt()));
        if (changes.equals(TournamentChanges.none())) {
            throw new IllegalArgumentException("At least one field to change is needed");
        }
        return changes;
    }

    private static Set<VenueId> venues(List<UUID> venueIds) {
        if (venueIds.isEmpty() || venueIds.contains(null)) {
            throw new IllegalArgumentException("venueIds needs at least one venue and no null");
        }
        return venueIds.stream().map(VenueId::new).collect(Collectors.toSet());
    }

    static String fingerprint(JsonMapper json, String operation, UUID tournamentId, Object body) {
        String canonical = operation + "\n" + tournamentId + "\n" + json.writeValueAsString(body);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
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
