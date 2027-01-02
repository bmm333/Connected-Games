package com.connectedgames.match.adapters.in.mqtt;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.connectedgames.match.application.port.in.RecordHubPresenceUseCase;
import com.connectedgames.match.domain.VenueId;

public class HubPresenceListener {

    private static final Logger log = LoggerFactory.getLogger(HubPresenceListener.class);

    private final RecordHubPresenceUseCase record;

    public HubPresenceListener(RecordHubPresenceUseCase record) {
        this.record = record;
    }

    public void onMessage(String topic, String payload) {
        VenueId venueId;
        boolean online;
        try {
            venueId = HubMessageParser.venueOf(topic, "presence");
            online = HubMessageParser.online(payload);
        } catch (IllegalArgumentException e) {
            log.warn("Unreadable hub presence on {}, dropped: {}", topic, e.getMessage());
            return;
        }
        try {
            record.record(venueId, online);
        } catch (RuntimeException e) {
            log.error("Hub presence on {} not recorded, the presence client reconnects to read it again", topic, e);
            throw e;
        }
    }
}
