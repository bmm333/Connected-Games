package com.connectedgames.tournament.adapters.in.mqtt;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import com.connectedgames.tournament.application.port.in.CompletedMatch;
import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.MatchId;
import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.ParticipantId;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TableId;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.VenueId;

import tools.jackson.databind.json.JsonMapper;

final class Messages {

    static final UUID TENANT = new UUID(1, 1);
    static final UUID MATCH = new UUID(2, 2);
    static final UUID TOURNAMENT_MATCH = new UUID(3, 3);
    static final UUID VENUE = new UUID(5, 5);
    static final UUID TABLE = new UUID(6, 6);
    static final UUID GAME_TYPE = new UUID(7, 7);
    static final Instant ENDED = Instant.parse("2026-11-29T10:00:00Z");

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private Messages() {
    }

    static Map<String, Object> side(String side, String participant, Object score) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("side", side);
        map.put("participantId", participant);
        map.put("displayName", side + " player");
        map.put("score", score);
        return map;
    }

    static Map<String, Object> message() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("eventId", UUID.randomUUID().toString());
        map.put("tenantId", TENANT.toString());
        map.put("venueId", VENUE.toString());
        map.put("tableId", TABLE.toString());
        map.put("matchId", MATCH.toString());
        map.put("gameTypeId", GAME_TYPE.toString());
        map.put("tournamentMatchId", TOURNAMENT_MATCH.toString());
        map.put("mode", "INDIVIDUAL");
        map.put("pointsToWin", 5);
        map.put("startedAt", "2026-11-29T09:50:00Z");
        map.put("endedAt", ENDED.toString());
        map.put("reason", "SCORE_REACHED");
        map.put("winnerSide", "RED");
        map.put("sides", new ArrayList<>(List.of(side("RED", "ada", 5), side("BLUE", "bob", 3))));
        map.put("points", List.of(Map.of("seq", 1, "side", "RED", "occurredAt", "2026-11-29T09:51:00Z")));
        return map;
    }

    static String json(Object value) {
        return JSON.writeValueAsString(value);
    }

    static String changed(Consumer<Map<String, Object>> change) {
        Map<String, Object> map = message();
        change.accept(map);
        return json(map);
    }

    static CompletedMatch expected() {
        return new CompletedMatch(new OrganizationId(TENANT), new VenueId(VENUE), new TableId(TABLE),
                new GameTypeId(GAME_TYPE), new MatchId(MATCH),
                new TournamentMatchId(TOURNAMENT_MATCH), false, Side.RED, new ParticipantId("ada"),
                new ParticipantId("bob"), 5, 3, ENDED);
    }
}
