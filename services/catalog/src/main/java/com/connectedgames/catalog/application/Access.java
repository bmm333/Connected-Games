package com.connectedgames.catalog.application;

import com.connectedgames.catalog.application.port.in.Caller;
import com.connectedgames.catalog.domain.venue.VenueId;

final class Access {

    private Access() {
    }

    static void requireManagerOf(Caller caller, VenueId venueId) {
        if (!caller.manages(venueId)) {
            throw new ForbiddenException("Only a manager of the venue can do this");
        }
    }

    static void requireGameAdmin(Caller caller) {
        if (!caller.gameAdmin()) {
            throw new ForbiddenException("Only a game admin can do this");
        }
    }

    static void requirePlatformAdmin(Caller caller) {
        if (!caller.platformAdmin()) {
            throw new ForbiddenException("Only a platform admin can do this");
        }
    }
}
