package com.connectedgames.match.adapters.in.web;

import com.connectedgames.match.Fixtures;
import com.connectedgames.match.application.HubStateNotFoundException;
import com.connectedgames.match.application.MatchNotFoundException;
import com.connectedgames.match.application.NotAManagerException;
import com.connectedgames.match.application.port.in.GetCurrentMatchUseCase;
import com.connectedgames.match.application.port.in.GetHubStateUseCase;
import com.connectedgames.match.application.port.in.GetMatchTimelineUseCase;
import com.connectedgames.match.application.port.in.GetMatchUseCase;
import com.connectedgames.match.application.port.in.GetSeatRequestUseCase;
import com.connectedgames.match.application.port.in.GetTablesActivityUseCase;
import com.connectedgames.match.application.port.in.LeaveSeatUseCase;
import com.connectedgames.match.application.port.in.ListHubStatesUseCase;
import com.connectedgames.match.application.port.in.TakeSeatUseCase;
import com.connectedgames.match.application.SeatRequestNotFoundException;
import com.connectedgames.match.domain.seat.SeatRequest;
import com.connectedgames.match.domain.seat.SeatRequestId;
import com.connectedgames.match.domain.EventId;
import com.connectedgames.match.domain.GameMode;
import com.connectedgames.match.domain.MatchId;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.event.EndReason;
import com.connectedgames.match.domain.event.GoalScored;
import com.connectedgames.match.domain.event.MatchEnded;
import com.connectedgames.match.domain.event.MatchEvent;
import com.connectedgames.match.domain.event.MatchStarted;
import com.connectedgames.match.domain.event.SideScore;
import com.connectedgames.match.domain.event.SideSetup;
import com.connectedgames.match.domain.hub.HubState;
import com.connectedgames.match.domain.match.Match;
import com.connectedgames.match.domain.match.TableActivity;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static com.connectedgames.match.domain.Side.BLUE;
import static com.connectedgames.match.domain.Side.RED;

/** Use cases with fixed answers: the web tests only check the http answers. */
@TestConfiguration
class StubUseCases {

    static final VenueId VENUE = new VenueId(UUID.randomUUID());
    static final TableId TABLE = new TableId(UUID.randomUUID());
    static final MatchId MATCH = new MatchId(UUID.randomUUID());
    static final MatchId FINISHED = new MatchId(UUID.randomUUID());
    static final Instant START = Instant.parse("2026-11-16T20:00:00Z");

    static final MatchStarted STARTED = new MatchStarted(new EventId(UUID.randomUUID()), VENUE, TABLE, MATCH, 1, START,
            Fixtures.TENANT, Fixtures.GAME_TYPE, null,
            GameMode.TEAM, 5, List.of(new SideSetup(RED, null, "Red"), new SideSetup(BLUE, "team-7", "Lightning")));
    static final GoalScored GOAL = new GoalScored(new EventId(UUID.randomUUID()), VENUE, TABLE, MATCH, 2,
            START.plusSeconds(60), RED);
    static final Match IN_PROGRESS = Match.replay(List.of(STARTED, GOAL)).orElseThrow();

    static final MatchEnded ENDED = new MatchEnded(new EventId(UUID.randomUUID()), VENUE, TABLE, FINISHED, 2,
            START.plusSeconds(600), EndReason.SCORE_REACHED,
            List.of(new SideScore(RED, 5), new SideScore(BLUE, 3)), RED);
    static final Match COMPLETED = Match.replay(List.of(
            new MatchStarted(new EventId(UUID.randomUUID()), VENUE, TABLE, FINISHED, 1, START, Fixtures.TENANT, Fixtures.GAME_TYPE,
                    Fixtures.TOURNAMENT_MATCH, GameMode.TEAM, 5,
                    List.of(new SideSetup(RED, null, "Red"), new SideSetup(BLUE, null, "Blue"))),
            ENDED)).orElseThrow();

    @Bean
    GetCurrentMatchUseCase getCurrentMatch() {
        return tableId -> {
            if (tableId.equals(TABLE)) {
                return IN_PROGRESS;
            }
            throw new MatchNotFoundException();
        };
    }

    @Bean
    GetMatchUseCase getMatch() {
        return matchId -> {
            if (matchId.equals(MATCH)) {
                return IN_PROGRESS;
            }
            if (matchId.equals(FINISHED)) {
                return COMPLETED;
            }
            throw new MatchNotFoundException();
        };
    }

    @Bean
    GetMatchTimelineUseCase getMatchTimeline() {
        return matchId -> {
            if (matchId.equals(MATCH)) {
                return List.<MatchEvent>of(STARTED, GOAL);
            }
            throw new MatchNotFoundException();
        };
    }

    @Bean
    TakeSeatUseCase takeSeat() {
        return (caller, seat) -> SeatRequest.join(new SeatRequestId(UUID.randomUUID()), seat.venueId(), seat.tableId(),
                caller.player().orElseThrow(), seat.side(), START);
    }

    @Bean
    LeaveSeatUseCase leaveSeat() {
        return (caller, venueId, tableId) -> SeatRequest.leave(new SeatRequestId(UUID.randomUUID()), venueId, tableId,
                caller.player().orElseThrow(), START);
    }

    @Bean
    GetSeatRequestUseCase getSeatRequest() {
        return (caller, id) -> caller.player()
                .map(player -> SeatRequest.join(id, VENUE, TABLE, player, RED, START))
                .orElseThrow(SeatRequestNotFoundException::new);
    }

    @Bean
    GetHubStateUseCase getHubState() {
        return (caller, venueId) -> {
            if (!caller.manages(venueId)) {
                throw new NotAManagerException();
            }
            if (!venueId.equals(VENUE)) {
                throw new HubStateNotFoundException();
            }
            return new HubState(VENUE, true, START, null, null);
        };
    }

    @Bean
    GetTablesActivityUseCase getTablesActivity() {
        return (caller, venueId) -> {
            if (!caller.manages(venueId)) {
                throw new NotAManagerException();
            }
            return List.of(new TableActivity(TABLE, START.plusSeconds(60), MATCH));
        };
    }

    @Bean
    ListHubStatesUseCase listHubStates() {
        return caller -> {
            if (!caller.platformAdmin()) {
                throw new NotAManagerException();
            }
            return List.of(new HubState(VENUE, true, START, null, null));
        };
    }
}
