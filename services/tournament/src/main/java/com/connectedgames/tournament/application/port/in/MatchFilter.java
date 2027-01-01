package com.connectedgames.tournament.application.port.in;

import java.util.Objects;

import com.connectedgames.tournament.domain.ParticipantId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.match.TournamentMatchStatus;

public record MatchFilter(Integer round, TournamentMatchStatus status, ParticipantId participantId, VenueId venueId,
                          Page page) {

    public MatchFilter {
        Objects.requireNonNull(page, "page");
    }
}
