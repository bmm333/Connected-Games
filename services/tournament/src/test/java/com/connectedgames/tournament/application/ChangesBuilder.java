package com.connectedgames.tournament.application;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;

import com.connectedgames.tournament.application.port.in.Change;
import com.connectedgames.tournament.application.port.in.TournamentChanges;
import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.standing.ScoringPolicy;
import com.connectedgames.tournament.domain.tournament.FormatSpec;

final class ChangesBuilder {

    private Optional<GameTypeId> gameTypeId = Optional.empty();
    private Optional<String> name = Optional.empty();
    private Optional<FormatSpec> format = Optional.empty();
    private Optional<ScoringPolicy> scoring = Optional.empty();
    private Optional<Integer> minParticipants = Optional.empty();
    private Optional<Set<VenueId>> venueIds = Optional.empty();
    private Change<String> description = Change.keep();
    private Change<Integer> maxParticipants = Change.keep();
    private Change<Instant> startsAt = Change.keep();
    private Change<Instant> registrationClosesAt = Change.keep();

    static ChangesBuilder changes() {
        return new ChangesBuilder();
    }

    ChangesBuilder gameType(GameTypeId value) {
        gameTypeId = Optional.of(value);
        return this;
    }

    ChangesBuilder name(String value) {
        name = Optional.of(value);
        return this;
    }

    ChangesBuilder format(FormatSpec value) {
        format = Optional.of(value);
        return this;
    }

    ChangesBuilder scoring(ScoringPolicy value) {
        scoring = Optional.of(value);
        return this;
    }

    ChangesBuilder min(int value) {
        minParticipants = Optional.of(value);
        return this;
    }

    ChangesBuilder venues(Set<VenueId> value) {
        venueIds = Optional.of(value);
        return this;
    }

    ChangesBuilder description(Change<String> value) {
        description = value;
        return this;
    }

    ChangesBuilder max(Change<Integer> value) {
        maxParticipants = value;
        return this;
    }

    ChangesBuilder startsAt(Change<Instant> value) {
        startsAt = value;
        return this;
    }

    ChangesBuilder registrationClosesAt(Change<Instant> value) {
        registrationClosesAt = value;
        return this;
    }

    TournamentChanges build() {
        return new TournamentChanges(gameTypeId, name, format, scoring, minParticipants, venueIds, description,
                maxParticipants, startsAt, registrationClosesAt);
    }
}
