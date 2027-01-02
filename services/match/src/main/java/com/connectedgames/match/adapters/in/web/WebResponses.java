package com.connectedgames.match.adapters.in.web;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.connectedgames.match.domain.GameMode;
import com.connectedgames.match.domain.Side;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.event.GoalScored;
import com.connectedgames.match.domain.event.MatchEnded;
import com.connectedgames.match.domain.event.MatchEvent;
import com.connectedgames.match.domain.event.MatchStarted;
import com.connectedgames.match.domain.hub.HubState;
import com.connectedgames.match.domain.hub.HubStatus;
import com.connectedgames.match.domain.match.Match;
import com.connectedgames.match.domain.match.MatchSide;
import com.connectedgames.match.domain.match.MatchStatus;
import com.connectedgames.match.domain.match.TableActivity;
import com.connectedgames.match.domain.seat.RefusalReason;
import com.connectedgames.match.domain.seat.SeatRequest;
import com.connectedgames.match.domain.seat.SeatRequestKind;
import com.connectedgames.match.domain.seat.SeatRequestStatus;
import com.fasterxml.jackson.annotation.JsonInclude;

final class WebResponses {
    private WebResponses() {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record MatchSideResponse(Side side,String participantId,String displayName, int score){
        static MatchSideResponse from(MatchSide s)
        {
            return new MatchSideResponse(s.side(), s.participantId(), s.displayName(), s.score());
        }
    }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record MatchResponse(UUID id,UUID tableId, UUID venueId, UUID gameTypeId, UUID tournamentMatchId, MatchStatus status, GameMode mode, int pointsToWin,
                        List<MatchSideResponse> sides,Side winnerSide,Instant startedAt, Instant endedAt)
    {
        static MatchResponse from(Match m){
            return new MatchResponse(m.id().value(), m.tableId().value(), m.venueId().value(), m.gameTypeId().value(),
                    m.tournamentMatchId() == null ? null : m.tournamentMatchId().value(), m.status(), m.mode(),
                    m.pointsToWin(), m.sides().stream().map(MatchSideResponse::from).toList(), m.winnerSide(),
                    m.startedAt(), m.endedAt());
        }
    }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record TimelineEntryResponse(int seq,String type,Instant occurredAt,Side side)
    {
        static TimelineEntryResponse from(MatchEvent event)
        {
            return switch(event)
            {
                case MatchStarted e -> new TimelineEntryResponse(e.seq(), "MatchStarted", e.occurredAt(), null);
                case GoalScored e -> new TimelineEntryResponse(e.seq(), "GoalScored", e.occurredAt(), e.side());
                case MatchEnded e -> new TimelineEntryResponse(e.seq(), "MatchEnded", e.occurredAt(), null);
            };
        }
    }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record SeatRequestResponse(UUID id, UUID tableId, SeatRequestKind kind, Side side, SeatRequestStatus status,
                               RefusalReason reason) {
        static SeatRequestResponse from(SeatRequest request) {
            return new SeatRequestResponse(request.id().value(), request.tableId().value(), request.kind(),
                    request.side(), request.status(), request.reason());
        }
    }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record HubStateResponse(UUID venueId, boolean online, Instant since, Instant lastStatusAt, String version,
                            List<UUID> tables, Long pendingEvents, Boolean localBroker) {
        static HubStateResponse from(HubState state) {
            HubStatus status = state.status();
            if (status == null) {
                return new HubStateResponse(state.venueId().value(), state.online(), state.since(), null, null, null,
                        null, null);
            }
            return new HubStateResponse(state.venueId().value(), state.online(), state.since(), state.lastStatusAt(),
                    status.version(), status.tables().stream().map(TableId::value).toList(), status.pendingEvents(),
                    status.localBroker());
        }
    }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record TableActivityResponse(UUID tableId, Instant lastEventAt, UUID currentMatchId) {
        static TableActivityResponse from(TableActivity activity) {
            return new TableActivityResponse(activity.tableId().value(), activity.lastEventAt(),
                    activity.currentMatchId() == null ? null : activity.currentMatchId().value());
        }
    }
}
