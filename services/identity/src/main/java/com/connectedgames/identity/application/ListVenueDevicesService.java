package com.connectedgames.identity.application;

import com.connectedgames.identity.application.port.in.Caller;
import com.connectedgames.identity.application.port.in.ListVenueDevicesUseCase;
import com.connectedgames.identity.application.port.out.DeviceRepository;
import com.connectedgames.identity.domain.device.Device;

import java.util.List;
import java.util.UUID;

public final class ListVenueDevicesService implements ListVenueDevicesUseCase {

    private final DeviceRepository devices;

    public ListVenueDevicesService(DeviceRepository devices) {
        this.devices = devices;
    }

    @Override
    public List<Device> listVenueDevices(Caller caller, UUID venueId) {
        if (!caller.manages(venueId)) {
            throw new NotVenueManagerException();
        }
        return devices.findByVenue(venueId);
    }
}
