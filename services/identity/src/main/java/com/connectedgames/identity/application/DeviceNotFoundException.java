package com.connectedgames.identity.application;

import com.connectedgames.identity.domain.device.DeviceId;

public class DeviceNotFoundException extends RuntimeException {

    public DeviceNotFoundException(DeviceId id) {
        super("Device " + id.value() + " does not exist");
    }
}
