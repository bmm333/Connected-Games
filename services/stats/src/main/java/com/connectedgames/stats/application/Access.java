package com.connectedgames.stats.application;

import com.connectedgames.stats.domain.stats.StatsFilter;

final class Access {
    private Access() {
    }

    static TenantScope scopeOf(Viewer viewer) {
        return switch (viewer) {
            case Viewer.OfTenants t -> new TenantScope.Of(t.tenants());
            case Viewer.OfPlatform _ -> new TenantScope.All();
            case Viewer.OfPlayer _ -> throw new NotAllowedException();
        };
    }

    static TenantScope leaderboardScopeOf(Viewer viewer, StatsFilter filter) {
        if (viewer instanceof Viewer.OfPlayer && filter.venueId() != null) {
            return new TenantScope.All();
        }
        return scopeOf(viewer);
    }

    static void mayReadParticipant(Viewer viewer, String participantId) {
        if (viewer instanceof Viewer.OfPlayer player && !player.playerId().equals(participantId)) {
            throw new NotAllowedException();
        }
    }
}
