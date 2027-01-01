package com.connectedgames.tournament.application.port.in;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.standing.ScoringPolicy;
import com.connectedgames.tournament.domain.tournament.FormatSpec;

public record TournamentChanges(Optional<GameTypeId> gameTypeId, Optional<String> name,
                                Optional<FormatSpec> format, Optional<ScoringPolicy> scoring,
                                Optional<Integer> minParticipants, Optional<Set<VenueId>> venueIds,
                                Change<String> description, Change<Integer> maxParticipants,
                                Change<Instant> startsAt, Change<Instant> registrationClosesAt) {

    public TournamentChanges {
        Objects.requireNonNull(gameTypeId, "gameTypeId");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(format, "format");
        Objects.requireNonNull(scoring, "scoring");
        Objects.requireNonNull(minParticipants, "minParticipants");
        Objects.requireNonNull(venueIds, "venueIds");
        venueIds = venueIds.map(Set::copyOf);
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(maxParticipants, "maxParticipants");
        Objects.requireNonNull(startsAt, "startsAt");
        Objects.requireNonNull(registrationClosesAt, "registrationClosesAt");
    }

    public static TournamentChanges none() {
        return new TournamentChanges(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Change.keep(), Change.keep(), Change.keep(), Change.keep());
    }
}
