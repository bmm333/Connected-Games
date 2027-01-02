package com.connectedgames.match.application.port.out;

import java.util.List;

import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.match.TableActivity;

public interface TableActivityRepository {

    List<TableActivity> findByVenue(VenueId venueId);
}
