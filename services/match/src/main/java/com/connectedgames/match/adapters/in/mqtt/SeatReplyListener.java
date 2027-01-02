package com.connectedgames.match.adapters.in.mqtt;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.connectedgames.match.application.port.in.RecordSeatReplyUseCase;
import com.connectedgames.match.application.port.in.SeatReply;
import com.connectedgames.match.domain.VenueId;

public class SeatReplyListener {

    private static final Logger log = LoggerFactory.getLogger(SeatReplyListener.class);

    private final RecordSeatReplyUseCase record;

    public SeatReplyListener(RecordSeatReplyUseCase record) {
        this.record = record;
    }

    public void onMessage(String topic, String payload) {
        VenueId venueId;
        SeatReply reply;
        try {
            venueId = HubMessageParser.venueOf(topic, "replies");
            reply = HubMessageParser.reply(payload);
        } catch (IllegalArgumentException e) {
            log.warn("Unreadable seat reply on {}, dropped: {}", topic, e.getMessage());
            return;
        }
        try {
            if (!record.record(venueId, reply)) {
                log.info("Seat reply {} on {} ignored: no request is waiting for it", reply.commandId().value(), topic);
            }
        } catch (RuntimeException e) {
            log.error("Seat reply on {} not recorded", topic, e);
        }
    }
}
