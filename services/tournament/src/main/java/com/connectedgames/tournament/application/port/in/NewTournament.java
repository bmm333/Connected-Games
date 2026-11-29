package com.connectedgames.tournament.application.port.in;

import java.time.Instant;
import java.util.Objects;

import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.standing.ScoringPolicy;
import com.connectedgames.tournament.domain.tournament.FormatSpec;

public record NewTournament(OrganizationId organizationId, VenueId venueId, GameTypeId gameTypeId, String name,
                            String description, FormatSpec format, ScoringPolicy scoring, int minParticipants,
                            Integer maxParticipants, Instant startsAt, Instant registrationClosesAt) {

    public NewTournament {
        Objects.requireNonNull(organizationId, "organizationId");
        Objects.requireNonNull(gameTypeId, "gameTypeId");
        Objects.requireNonNull(format, "format");
        Objects.requireNonNull(scoring, "scoring");
    }
}
