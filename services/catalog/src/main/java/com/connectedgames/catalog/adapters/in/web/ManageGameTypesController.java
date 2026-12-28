package com.connectedgames.catalog.adapters.in.web;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.connectedgames.catalog.adapters.in.web.WebResponses.GameTypeResponse;
import com.connectedgames.catalog.adapters.in.web.WebResponses.SensorResponse;
import com.connectedgames.catalog.application.port.in.ManageGameTypesUseCase;
import com.connectedgames.catalog.domain.gametype.GameTypeId;

import tools.jackson.databind.JsonNode;

@RestController
class ManageGameTypesController {

    private final ManageGameTypesUseCase manageGameTypes;

    ManageGameTypesController(ManageGameTypesUseCase manageGameTypes) {
        this.manageGameTypes = manageGameTypes;
    }

    @PostMapping("/game-types")
    @ResponseStatus(HttpStatus.CREATED)
    GameTypeResponse create(@AuthenticationPrincipal Jwt token, @RequestBody JsonNode body) {
        return GameTypeResponse.from(manageGameTypes.create(CallerResolver.of(token), WebRequests.newGameType(body)));
    }

    @PatchMapping("/game-types/{gameTypeId}")
    GameTypeResponse update(@AuthenticationPrincipal Jwt token, @PathVariable UUID gameTypeId,
                            @RequestBody JsonNode body) {
        return GameTypeResponse.from(manageGameTypes.update(CallerResolver.of(token), new GameTypeId(gameTypeId),
                WebRequests.gameTypeChanges(body)));
    }

    @DeleteMapping("/game-types/{gameTypeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Jwt token, @PathVariable UUID gameTypeId) {
        manageGameTypes.delete(CallerResolver.of(token), new GameTypeId(gameTypeId));
    }

    @PutMapping("/game-types/{gameTypeId}/sensors")
    List<SensorResponse> replaceSensors(@AuthenticationPrincipal Jwt token, @PathVariable UUID gameTypeId,
                                        @RequestBody JsonNode body) {
        return manageGameTypes.replaceSensors(CallerResolver.of(token), new GameTypeId(gameTypeId),
                        WebRequests.sensors(body))
                .stream().map(SensorResponse::from).toList();
    }
}
