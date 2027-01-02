package com.connectedgames.match.domain.hub;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.Objects;

import com.connectedgames.match.domain.VenueId;

public record HubState(VenueId venueId, boolean online, Instant since, Instant lastStatusAt, HubStatus status) {

    public static final Duration MAX_SILENCE = Duration.ofMinutes(3);

    public static final Comparator<HubState> OFFLINE_FIRST = Comparator.comparing(HubState::online)
            .thenComparing(state -> state.venueId().value().toString());

    public HubState {
        Objects.requireNonNull(venueId, "venueId");
        Objects.requireNonNull(since, "since");
        if ((lastStatusAt == null) != (status == null)) {
            throw new IllegalArgumentException("A status comes with the time it arrived, and that time with a status");
        }
    }

    public boolean isOnlineAt(Instant now) {
        return online && (lastStatusAt == null || !now.isAfter(lastStatusAt.plus(MAX_SILENCE)));
    }

    public HubState seenAt(Instant now) {
        if (!online || isOnlineAt(now)) {
            return this;
        }
        Instant silentSince = lastStatusAt.plus(MAX_SILENCE);
        return new HubState(venueId, false, silentSince.isAfter(since) ? silentSince : since, lastStatusAt, status);
    }
}
