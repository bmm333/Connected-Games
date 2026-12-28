package com.connectedgames.catalog.application.port.in;

import com.connectedgames.catalog.domain.venue.Venue;
import com.connectedgames.catalog.domain.venue.VenueId;

public interface ManageVenuesUseCase {

    Venue create(Caller caller, NewVenue venue);

    Venue update(Caller caller, VenueId venueId, VenueChanges changes);

    void delete(Caller caller, VenueId venueId);
}
