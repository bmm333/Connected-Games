package com.connectedgames.match.application;

import java.time.Clock;
import java.util.UUID;
import java.util.function.Supplier;

import com.connectedgames.match.application.port.in.Caller;
import com.connectedgames.match.application.port.in.LeaveSeatUseCase;
import com.connectedgames.match.application.port.in.TakeSeat;
import com.connectedgames.match.application.port.in.TakeSeatUseCase;
import com.connectedgames.match.application.port.out.HubCommands;
import com.connectedgames.match.application.port.out.HubStateRepository;
import com.connectedgames.match.application.port.out.SeatCommand;
import com.connectedgames.match.application.port.out.SeatRequestRepository;
import com.connectedgames.match.domain.PlayerId;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.seat.DisplayName;
import com.connectedgames.match.domain.seat.JoinCode;
import com.connectedgames.match.domain.seat.SeatRequest;
import com.connectedgames.match.domain.seat.SeatRequestId;

public final class SeatService implements TakeSeatUseCase, LeaveSeatUseCase {

    private final SeatRequestRepository requests;
    private final HubStateRepository hubs;
    private final HubCommands commands;
    private final Clock clock;
    private final Supplier<UUID> ids;

    public SeatService(SeatRequestRepository requests, HubStateRepository hubs, HubCommands commands, Clock clock,
                       Supplier<UUID> ids) {
        this.requests = requests;
        this.hubs = hubs;
        this.commands = commands;
        this.clock = clock;
        this.ids = ids;
    }

    @Override
    public SeatRequest takeSeat(Caller caller, TakeSeat seat) {
        PlayerId player = playerOf(caller);
        DisplayName name = displayName(seat.displayName());
        JoinCode code = joinCode(seat.joinCode());
        SeatRequest request = SeatRequest.join(nextId(), seat.venueId(), seat.tableId(), player, seat.side(),
                clock.instant());
        return send(request, new SeatCommand.JoinSide(request.id(), seat.venueId(), seat.tableId(), player,
                seat.side(), name, code));
    }

    @Override
    public SeatRequest leaveSeat(Caller caller, VenueId venueId, TableId tableId) {
        PlayerId player = playerOf(caller);
        SeatRequest request = SeatRequest.leave(nextId(), venueId, tableId, player, clock.instant());
        return send(request, new SeatCommand.LeaveSide(request.id(), venueId, tableId, player));
    }

    private SeatRequest send(SeatRequest request, SeatCommand command) {
        if (hubs.findByVenue(request.venueId()).filter(hub -> hub.isOnlineAt(clock.instant())).isEmpty()) {
            throw new HubOfflineException();
        }
        requests.save(request);
        commands.send(command);
        return request;
    }

    private SeatRequestId nextId() {
        return new SeatRequestId(ids.get());
    }

    private static PlayerId playerOf(Caller caller) {
        return caller.player().orElseThrow(NotAPlayerException::new);
    }

    private static DisplayName displayName(String value) {
        try {
            return new DisplayName(value);
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException(e.getMessage());
        }
    }

    private static JoinCode joinCode(String value) {
        try {
            return new JoinCode(value);
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException(e.getMessage());
        }
    }
}
