package com.connectedgames.match.application.port.in;

import com.connectedgames.match.domain.VenueId;

public interface RecordSeatReplyUseCase {

    boolean record(VenueId venueId, SeatReply reply);
}
