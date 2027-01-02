package com.connectedgames.identity.application;

import com.connectedgames.identity.application.port.out.DeviceRepository;
import com.connectedgames.identity.domain.device.Device;
import com.connectedgames.identity.domain.device.DeviceId;
import com.connectedgames.identity.domain.device.Surface;

import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

class InMemoryDeviceRepository implements DeviceRepository {

    private final Map<DeviceId, Device> devices = new HashMap<>();

    @Override
    public void save(Device device) {
        devices.put(device.id(), device);
    }

    @Override
    public Optional<Device> findById(DeviceId id) {
        return Optional.ofNullable(devices.get(id));
    }

    @Override
    public Optional<Device> findByIdForUpdate(DeviceId id) {
        return findById(id);
    }

    @Override
    public Optional<Device> findByTableForUpdate(UUID tableId, Surface surface) {
        return devices.values().stream()
                .filter(d -> d.tableId().equals(tableId) && d.surface() == surface).findFirst();
    }

    @Override
    public List<Device> findByVenue(UUID venueId) {
        return devices.values().stream()
                .filter(d -> d.venueId().equals(venueId))
                .sorted(Comparator.comparing(Device::lastSeenAt).reversed()
                        .thenComparing(d -> d.id().value()))
                .toList();
    }

    @Override
    public void markSeen(DeviceId id, Instant at) {
        devices.computeIfPresent(id, (key, device) -> device.seen(at));
    }

    @Override
    public void delete(DeviceId id) {
        devices.remove(id);
    }

    int count() { return devices.size(); }
}
