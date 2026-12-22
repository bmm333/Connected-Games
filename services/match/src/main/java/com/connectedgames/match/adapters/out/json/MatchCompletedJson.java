package com.connectedgames.match.adapters.out.json;

import com.connectedgames.match.application.port.out.MatchCompleted;
import com.connectedgames.match.domain.GameMode;
import com.connectedgames.match.domain.Side;
import com.connectedgames.match.domain.event.EndReason;
import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;


/**
 *  Json of contracts/schemas/match-completed.json One class for mqtt and sns
 *  stats and tournament read the same body whatever carried it. Fields that are missing are left out, the schema does not accept null
 * */
public final class MatchCompletedJson {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private record SideMessage(Side side,String participantId,String displayName,int score) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private record PointMessage(int seq,Side side,Instant occurredAt) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private record CompletedMessage(String eventId,String tenantId,String venueId,String tableId,String matchId,
    String gameTypeId,String tournamentMatchId,GameMode mode,int pointsToWin,Instant startedAt,Instant endedAt,
    EndReason reason,Side winnerSide,List<SideMessage> sides,List<PointMessage>points){}
    private MatchCompletedJson() {
    }

    public static String write(MatchCompleted m) {
        return JSON.writeValueAsString(new CompletedMessage(m.eventId().value().toString(), m.tenantId().value(),
                m.venueId().value().toString(), m.tableId().value().toString(), m.matchId().value().toString(),
                m.gameTypeId().value().toString(),
                m.tournamentMatchId() == null ? null : m.tournamentMatchId().value().toString(),
                m.mode(), m.pointsToWin(), m.startedAt(), m.endedAt(), m.reason(), m.winnerSide(),
                m.sides().stream().map(s -> new SideMessage(s.side(), s.participantId(), s.displayName(), s.score())).toList(),
                m.points().stream().map(x -> new PointMessage(x.seq(), x.side(), x.occurredAt())).toList()));
    }

}
