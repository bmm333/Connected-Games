package com.connectedgames.tournament.application.port.in;

import java.util.Objects;
import java.util.Set;

import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.PlayerId;

public record Caller(Set<OrganizationId> managerOf, PlayerId playerId) {

    public Caller {
        Objects.requireNonNull(managerOf, "managerOf");
        managerOf = Set.copyOf(managerOf);
    }

    public boolean manages(OrganizationId organizationId) {
        return managerOf.contains(organizationId);
    }

    public boolean is(PlayerId other) {
        return playerId != null && playerId.equals(other);
    }
}
