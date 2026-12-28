package com.connectedgames.catalog.application.port.in;

import java.util.Objects;
import java.util.Optional;

import com.connectedgames.catalog.domain.venue.VenueType;

public record VenueChanges(Optional<String> name, Optional<String> address, Optional<String> city,
                           Optional<VenueType> type) {

    public VenueChanges {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(address, "address");
        Objects.requireNonNull(city, "city");
        Objects.requireNonNull(type, "type");
    }

    public boolean isEmpty() {
        return name.isEmpty() && address.isEmpty() && city.isEmpty() && type.isEmpty();
    }
}
