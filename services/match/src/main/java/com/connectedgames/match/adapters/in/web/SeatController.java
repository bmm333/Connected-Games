package com.connectedgames.match.adapters.in.web;

import java.net.URI;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.connectedgames.match.adapters.in.web.WebResponses.SeatRequestResponse;
import com.connectedgames.match.application.port.in.GetSeatRequestUseCase;
import com.connectedgames.match.application.port.in.LeaveSeatUseCase;
import com.connectedgames.match.application.port.in.TakeSeatUseCase;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.seat.SeatRequest;
import com.connectedgames.match.domain.seat.SeatRequestId;

import jakarta.servlet.http.HttpServletRequest;
import tools.jackson.databind.JsonNode;

@RestController
class SeatController {

    private final TakeSeatUseCase takeSeat;
    private final LeaveSeatUseCase leaveSeat;
    private final GetSeatRequestUseCase getSeatRequest;

    SeatController(TakeSeatUseCase takeSeat, LeaveSeatUseCase leaveSeat, GetSeatRequestUseCase getSeatRequest) {
        this.takeSeat = takeSeat;
        this.leaveSeat = leaveSeat;
        this.getSeatRequest = getSeatRequest;
    }

    @PostMapping("/tables/{tableId}/seats")
    ResponseEntity<SeatRequestResponse> take(@AuthenticationPrincipal Jwt token, @PathVariable UUID tableId,
                                             @RequestBody JsonNode body, HttpServletRequest http) {
        SeatRequest request = takeSeat.takeSeat(CallerResolver.of(token),
                SeatRequests.takeSeat(new TableId(tableId), body));
        return accepted(request, http);
    }

    @DeleteMapping("/tables/{tableId}/seats/mine")
    ResponseEntity<SeatRequestResponse> leave(@AuthenticationPrincipal Jwt token, @PathVariable UUID tableId,
                                              @RequestParam UUID venueId, HttpServletRequest http) {
        SeatRequest request = leaveSeat.leaveSeat(CallerResolver.of(token), new VenueId(venueId),
                new TableId(tableId));
        return accepted(request, http);
    }

    @GetMapping("/seat-requests/{requestId}")
    SeatRequestResponse get(@AuthenticationPrincipal Jwt token, @PathVariable UUID requestId) {
        return SeatRequestResponse.from(getSeatRequest.getSeatRequest(CallerResolver.of(token),
                new SeatRequestId(requestId)));
    }

    private static ResponseEntity<SeatRequestResponse> accepted(SeatRequest request, HttpServletRequest http) {
        return ResponseEntity.accepted()
                .location(URI.create(http.getContextPath() + "/seat-requests/" + request.id().value()))
                .body(SeatRequestResponse.from(request));
    }
}
