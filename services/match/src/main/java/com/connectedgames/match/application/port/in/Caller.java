package com.connectedgames.match.application.port.in;

import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import com.connectedgames.match.domain.PlayerId;
import com.connectedgames.match.domain.VenueId;

public record Caller(String kind, String playerId, Set<VenueId> managedVenues, boolean platformAdmin) {

    private static final Set<String> PLAYER_KINDS = Set.of("GUEST", "USER");

    public Caller {
        Objects.requireNonNull(managedVenues, "managedVenues");
        managedVenues = Set.copyOf(managedVenues);
    }

    public Caller(String kind, String playerId) {
        this(kind, playerId, Set.of(), false);
    }

    public Optional<PlayerId> player() {
        if (kind == null || !PLAYER_KINDS.contains(kind) || !PlayerId.fits(playerId)) {
            return Optional.empty();
        }
        return Optional.of(new PlayerId(playerId));
    }

    public boolean manages(VenueId venueId) {
        return platformAdmin || managedVenues.contains(venueId);
    }
}
