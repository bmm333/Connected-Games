package com.connectedgames.match.adapters.in.mqtt;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.connectedgames.match.application.port.in.RecordHubStatusUseCase;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.hub.HubStatus;

public class HubStatusListener {

    private static final Logger log = LoggerFactory.getLogger(HubStatusListener.class);

    private final RecordHubStatusUseCase record;

    public HubStatusListener(RecordHubStatusUseCase record) {
        this.record = record;
    }

    public void onMessage(String topic, String payload) {
        VenueId venueId;
        HubStatus status;
        try {
            venueId = HubMessageParser.venueOf(topic, "status");
            status = HubMessageParser.status(payload);
        } catch (IllegalArgumentException e) {
            log.warn("Unreadable hub status on {}, dropped: {}", topic, e.getMessage());
            return;
        }
        try {
            record.record(venueId, status);
        } catch (RuntimeException e) {
            log.error("Hub status on {} not recorded", topic, e);
        }
    }
}
