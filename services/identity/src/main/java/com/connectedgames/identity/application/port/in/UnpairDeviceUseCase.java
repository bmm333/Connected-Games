package com.connectedgames.identity.application.port.in;

import com.connectedgames.identity.domain.device.DeviceId;

public interface UnpairDeviceUseCase {

    void unpairDevice(Caller caller, DeviceId deviceId);
}
