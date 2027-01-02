package com.connectedgames.match.application;

import java.util.Optional;

import com.connectedgames.match.application.port.in.RecordSeatReplyUseCase;
import com.connectedgames.match.application.port.in.SeatReply;
import com.connectedgames.match.application.port.out.SeatRequestRepository;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.seat.SeatRequest;

public final class RecordSeatReplyService implements RecordSeatReplyUseCase {

    private final SeatRequestRepository requests;

    public RecordSeatReplyService(SeatRequestRepository requests) {
        this.requests = requests;
    }

    @Override
    public boolean record(VenueId venueId, SeatReply reply) {
        Optional<SeatRequest> waiting = requests.findById(reply.commandId())
                .filter(request -> request.venueId().equals(venueId) && request.tableId().equals(reply.tableId()))
                .filter(SeatRequest::isWaiting);
        waiting.ifPresent(request -> requests.save(switch (reply) {
            case SeatReply.Accepted _ -> request.accept();
            case SeatReply.Refused refused -> request.refuse(refused.reason());
        }));
        return waiting.isPresent();
    }
}
