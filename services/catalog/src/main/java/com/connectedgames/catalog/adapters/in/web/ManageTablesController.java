package com.connectedgames.catalog.adapters.in.web;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.connectedgames.catalog.adapters.in.web.WebRequests.NewTableRequest;
import com.connectedgames.catalog.adapters.in.web.WebResponses.TableResponse;
import com.connectedgames.catalog.application.port.in.ManageTablesUseCase;
import com.connectedgames.catalog.domain.table.TableId;
import com.connectedgames.catalog.domain.venue.VenueId;

import tools.jackson.databind.JsonNode;

@RestController
class ManageTablesController {

    private final ManageTablesUseCase manageTables;

    ManageTablesController(ManageTablesUseCase manageTables) {
        this.manageTables = manageTables;
    }

    @PostMapping("/venues/{venueId}/tables")
    @ResponseStatus(HttpStatus.CREATED)
    TableResponse create(@AuthenticationPrincipal Jwt token, @PathVariable UUID venueId,
                         @RequestBody NewTableRequest request) {
        return TableResponse.from(manageTables.create(CallerResolver.of(token), new VenueId(venueId),
                request.toDomain()));
    }

    @PatchMapping("/tables/{tableId}")
    TableResponse update(@AuthenticationPrincipal Jwt token, @PathVariable UUID tableId,
                         @RequestBody JsonNode body) {
        return TableResponse.from(manageTables.update(CallerResolver.of(token), new TableId(tableId),
                WebRequests.tableChanges(body)));
    }

    @DeleteMapping("/tables/{tableId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Jwt token, @PathVariable UUID tableId) {
        manageTables.delete(CallerResolver.of(token), new TableId(tableId));
    }
}
