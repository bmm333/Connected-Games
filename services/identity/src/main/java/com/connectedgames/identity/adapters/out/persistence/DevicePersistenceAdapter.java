package com.connectedgames.identity.adapters.out.persistence;

import com.connectedgames.identity.application.port.out.DeviceRepository;
import com.connectedgames.identity.domain.device.Device;
import com.connectedgames.identity.domain.device.DeviceId;
import com.connectedgames.identity.domain.device.Surface;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Implements the DeviceRepository port with JPA. */
@Component
class DevicePersistenceAdapter implements DeviceRepository {

    private final DeviceJpaRepository jpa;

    DevicePersistenceAdapter(DeviceJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public void save(Device device) {
        jpa.save(DeviceEntity.from(device));
    }

    @Override
    public Optional<Device> findById(DeviceId id) {
        return jpa.findById(id.value()).map(DeviceEntity::toDomain);
    }

    @Override
    public Optional<Device> findByIdForUpdate(DeviceId id) {
        return jpa.findByIdForUpdate(id.value()).map(DeviceEntity::toDomain);
    }

    @Override
    public Optional<Device> findByTableForUpdate(UUID tableId, Surface surface) {
        return jpa.findByTableForUpdate(tableId, surface).map(DeviceEntity::toDomain);
    }

    @Override
    public List<Device> findByVenue(UUID venueId) {
        return jpa.findByVenue(venueId).stream().map(DeviceEntity::toDomain).toList();
    }

    @Override
    public void markSeen(DeviceId id, Instant at) {
        jpa.markSeen(id.value(), at);
    }

    @Override
    public void delete(DeviceId id) {
        jpa.deleteById(id.value());
        jpa.flush();
    }
}
