package com.connectedgames.identity.adapters.in.web;

import com.connectedgames.identity.adapters.in.web.WebRequests.PairDeviceRequest;
import com.connectedgames.identity.adapters.in.web.WebRequests.PairingCodeRequest;
import com.connectedgames.identity.adapters.in.web.WebResponses.PairedDeviceResponse;
import com.connectedgames.identity.adapters.in.web.WebResponses.PairingCodeResponse;
import com.connectedgames.identity.adapters.in.web.WebResponses.SessionResponse;
import com.connectedgames.identity.application.port.in.CreatePairingCodeUseCase;
import com.connectedgames.identity.application.port.in.ListVenueDevicesUseCase;
import com.connectedgames.identity.application.port.in.PairDeviceUseCase;
import com.connectedgames.identity.application.port.in.UnpairDeviceUseCase;
import com.connectedgames.identity.domain.device.DeviceId;
import com.connectedgames.identity.domain.device.PairingCode;
import com.connectedgames.identity.domain.session.SessionKind;
import com.connectedgames.identity.domain.user.UserId;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

/** Devices endpoints of contracts/openapi/identity.yaml: pairing codes and pairing */
@RestController
class DeviceController {

    private final CreatePairingCodeUseCase createPairingCode;
    private final PairDeviceUseCase pairDevice;
    private final ListVenueDevicesUseCase listVenueDevices;
    private final UnpairDeviceUseCase unpairDevice;

    DeviceController(CreatePairingCodeUseCase createPairingCode, PairDeviceUseCase pairDevice,
                     ListVenueDevicesUseCase listVenueDevices, UnpairDeviceUseCase unpairDevice) {
        this.createPairingCode = createPairingCode;
        this.pairDevice = pairDevice;
        this.listVenueDevices = listVenueDevices;
        this.unpairDevice = unpairDevice;
    }

    @PostMapping("/devices/pairing-codes")
    ResponseEntity<PairingCodeResponse> createPairingCode(@Valid @RequestBody PairingCodeRequest request,
                                                          @AuthenticationPrincipal Jwt token) {
        // for a guest or a device the sub is not an account
        if (AccessTokens.kind(token) != SessionKind.USER) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a venue manager can create pairing codes");
        }
        PairingCode code = createPairingCode.createPairingCode(new UserId(AccessTokens.subject(token)),
                request.venueId(), request.tableId(), request.surface());
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(PairingCodeResponse.from(code));
    }

    @PostMapping("/devices/pair")
    ResponseEntity<SessionResponse> pairDevice(@Valid @RequestBody PairDeviceRequest request) {
        return SessionController.withTokens(pairDevice.pairDevice(request.pairingCode(), request.surface()));
    }

    @GetMapping("/venues/{venueId}/devices")
    List<PairedDeviceResponse> listVenueDevices(@PathVariable UUID venueId, @AuthenticationPrincipal Jwt token) {
        return listVenueDevices.listVenueDevices(CallerResolver.of(token), venueId).stream()
                .map(PairedDeviceResponse::from).toList();
    }

    @DeleteMapping("/devices/{deviceId}")
    ResponseEntity<Void> unpairDevice(@PathVariable UUID deviceId, @AuthenticationPrincipal Jwt token) {
        unpairDevice.unpairDevice(CallerResolver.of(token), new DeviceId(deviceId));
        return ResponseEntity.noContent().build();
    }
}
