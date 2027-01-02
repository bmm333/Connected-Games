package com.connectedgames.match.application.port.in;

import java.util.Optional;
import java.util.Set;

import com.connectedgames.match.domain.PlayerId;

public record Caller(String kind, String playerId) {

    private static final Set<String> PLAYER_KINDS = Set.of("GUEST", "USER");

    public Optional<PlayerId> player() {
        if (kind == null || !PLAYER_KINDS.contains(kind) || !PlayerId.fits(playerId)) {
            return Optional.empty();
        }
        return Optional.of(new PlayerId(playerId));
    }
}
