package com.connectedgames.identity.application.port.in;

import java.util.Objects;
import java.util.UUID;

import com.connectedgames.identity.domain.user.Role;

public record RequestedRole(Role role, UUID venueId, UUID organizationId) {

    public RequestedRole {
        Objects.requireNonNull(role, "role");
    }
}
