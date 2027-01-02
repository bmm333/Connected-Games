package com.connectedgames.identity.application;

import com.connectedgames.identity.application.port.out.DeviceRepository;
import com.connectedgames.identity.application.port.out.SessionRepository;
import com.connectedgames.identity.domain.device.Device;

import java.time.Instant;

final class PairedDevices {

    private PairedDevices() {
    }

    static void unpair(DeviceRepository devices, SessionRepository sessions, Device device, Instant now) {
        sessions.findBySubject(device.id().value()).forEach(session -> sessions.save(session.revoked(now)));
        devices.delete(device.id());
    }
}
