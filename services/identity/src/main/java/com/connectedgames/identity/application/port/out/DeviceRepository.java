package com.connectedgames.identity.application.port.out;

import com.connectedgames.identity.domain.device.Device;
import com.connectedgames.identity.domain.device.DeviceId;
import com.connectedgames.identity.domain.device.Surface;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DeviceRepository {

    void save(Device device);

    Optional<Device> findById(DeviceId id);

    Optional<Device> findByIdForUpdate(DeviceId id);

    Optional<Device> findByTableForUpdate(UUID tableId, Surface surface);

    List<Device> findByVenue(UUID venueId);

    void markSeen(DeviceId id, Instant at);

    /** Done in the database when it returns, so the table is free for the next device */
    void delete(DeviceId id);
}
