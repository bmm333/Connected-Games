package com.connectedgames.tournament.adapters.in.mqtt;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.connectedgames.tournament.application.port.in.CompletedMatch;
import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.MatchId;
import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.ParticipantId;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TableId;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.VenueId;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

final class MatchCompletedParser {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record Message(UUID tenantId,UUID venueId,UUID tableId,UUID gameTypeId,UUID matchId,
                           UUID tournamentMatchId,String reason,Side winnerSide,List<SidePayload> sides,
                           Instant endedAt){}
    @JsonIgnoreProperties(ignoreUnknown = true)
    private record SidePayload(Side side,String participantId,Integer score){}
    
    CompletedMatch parse(String payload){
        try{
            return toEvent(JSON.readValue(payload,Message.class));
        } catch(JacksonException | IllegalArgumentException | NullPointerException e){
            throw new UnreadableMessageException("Not a valid MatchCompleted: " + e.getMessage());
        }
    }

    private static CompletedMatch toEvent(Message message) {
        Objects.requireNonNull(message.reason(),"reason");
        Objects.requireNonNull(message.sides(),"sides");
        SidePayload red= only(message.sides(),Side.RED);
        SidePayload blue=only(message.sides(),Side.BLUE);
        return new CompletedMatch(new OrganizationId(message.tenantId()),
                message.venueId() == null ? null : new VenueId(message.venueId()),
                message.tableId() == null ? null : new TableId(message.tableId()),
                message.gameTypeId() == null ? null : new GameTypeId(message.gameTypeId()),
                new MatchId(message.matchId()),
                message.tournamentMatchId() == null ? null : new TournamentMatchId(message.tournamentMatchId()),
                message.reason().equals("CANCELLED"), message.winnerSide(), participant(red), participant(blue),
                score(red), score(blue), message.endedAt());
    }
    private static SidePayload only(List<SidePayload> sides, Side side) {
        List<SidePayload> found = sides.stream().filter(payload -> payload.side() == side).toList();
        if (found.size() != 1) {
            throw new IllegalArgumentException("Exactly one " + side + " side is needed");
        }
        return found.getFirst();
    }

    private static ParticipantId participant(SidePayload side) {
        return side.participantId() == null ? null : new ParticipantId(side.participantId());
    }

    private static int score(SidePayload side) {
        return Objects.requireNonNull(side.score(), "score");
    }
}
