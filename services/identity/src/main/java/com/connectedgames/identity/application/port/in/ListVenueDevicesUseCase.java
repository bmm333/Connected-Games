package com.connectedgames.identity.application.port.in;

import com.connectedgames.identity.domain.device.Device;

import java.util.List;
import java.util.UUID;

public interface ListVenueDevicesUseCase {

    List<Device> listVenueDevices(Caller caller, UUID venueId);
}
