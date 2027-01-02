package com.connectedgames.identity.application;

import com.connectedgames.identity.application.port.in.Caller;
import com.connectedgames.identity.application.port.in.UnpairDeviceUseCase;
import com.connectedgames.identity.application.port.out.DeviceRepository;
import com.connectedgames.identity.application.port.out.SessionRepository;
import com.connectedgames.identity.domain.device.Device;
import com.connectedgames.identity.domain.device.DeviceId;

import java.time.Clock;

public final class UnpairDeviceService implements UnpairDeviceUseCase {

    private final DeviceRepository devices;
    private final SessionRepository sessions;
    private final Clock clock;

    public UnpairDeviceService(DeviceRepository devices, SessionRepository sessions, Clock clock) {
        this.devices = devices;
        this.sessions = sessions;
        this.clock = clock;
    }

    @Override
    public void unpairDevice(Caller caller, DeviceId deviceId) {
        Device device = devices.findByIdForUpdate(deviceId).orElseThrow(() -> new DeviceNotFoundException(deviceId));
        if (!caller.manages(device.venueId())) {
            throw new NotVenueManagerException();
        }
        PairedDevices.unpair(devices, sessions, device, clock.instant());
    }
}
