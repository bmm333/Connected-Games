package com.connectedgames.catalog.application.port.in;

import java.util.Objects;

import com.connectedgames.catalog.domain.OrganizationId;
import com.connectedgames.catalog.domain.venue.VenueType;

public record NewVenue(OrganizationId organizationId, String name, String address, String city, VenueType type) {

    public NewVenue {
        Objects.requireNonNull(organizationId, "organizationId");
        Objects.requireNonNull(type, "type");
    }
}
