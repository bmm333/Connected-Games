package com.connectedgames.identity.domain.device;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record Device(DeviceId id,UUID  venueId,UUID organizationId,UUID tableId,Surface surface, Instant pairedAt,
                     Instant lastSeenAt) {
    public Device{
        Objects.requireNonNull(id,"id");
        Objects.requireNonNull(venueId,"venueId");
        Objects.requireNonNull(organizationId,"organizationId");
        Objects.requireNonNull(tableId,"tableId");
        Objects.requireNonNull(surface,"surface");
        Objects.requireNonNull(pairedAt,"pairedAt");
        Objects.requireNonNull(lastSeenAt,"lastSeenAt");
        if(lastSeenAt.isBefore(pairedAt)){
            throw new IllegalArgumentException("A device cannot be seen before it is paired");
        }
    }
    public static Device pair(DeviceId id,UUID venueId,UUID organizationId,UUID tableId,Surface surface,Instant now)
    {
        return new Device(id, venueId, organizationId, tableId, surface, now, now);
    }
    public Device seen(Instant at)
    {
        if(!at.isAfter(lastSeenAt))
        {
            return this;
        }
        return new Device(id, venueId, organizationId, tableId, surface, pairedAt, at);
    }
}
