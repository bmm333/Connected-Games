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

import com.connectedgames.catalog.adapters.in.web.WebResponses.OrganizationResponse;
import com.connectedgames.catalog.adapters.in.web.WebResponses.VenueResponse;
import com.connectedgames.catalog.application.port.in.ManageOrganizationsUseCase;
import com.connectedgames.catalog.application.port.in.ManageVenuesUseCase;
import com.connectedgames.catalog.domain.OrganizationId;
import com.connectedgames.catalog.domain.venue.VenueId;

import tools.jackson.databind.JsonNode;

@RestController
class ManagePlacesController {

    private final ManageOrganizationsUseCase manageOrganizations;
    private final ManageVenuesUseCase manageVenues;

    ManagePlacesController(ManageOrganizationsUseCase manageOrganizations, ManageVenuesUseCase manageVenues) {
        this.manageOrganizations = manageOrganizations;
        this.manageVenues = manageVenues;
    }

    @PostMapping("/organizations")
    @ResponseStatus(HttpStatus.CREATED)
    OrganizationResponse createOrganization(@AuthenticationPrincipal Jwt token, @RequestBody JsonNode body) {
        return OrganizationResponse.from(manageOrganizations.create(CallerResolver.of(token),
                WebRequests.newOrganization(body)));
    }

    @PatchMapping("/organizations/{organizationId}")
    OrganizationResponse renameOrganization(@AuthenticationPrincipal Jwt token, @PathVariable UUID organizationId,
                                            @RequestBody JsonNode body) {
        return OrganizationResponse.from(manageOrganizations.rename(CallerResolver.of(token),
                new OrganizationId(organizationId), WebRequests.organizationName(body)));
    }

    @PostMapping("/venues")
    @ResponseStatus(HttpStatus.CREATED)
    VenueResponse createVenue(@AuthenticationPrincipal Jwt token, @RequestBody JsonNode body) {
        return VenueResponse.from(manageVenues.create(CallerResolver.of(token), WebRequests.newVenue(body)));
    }

    @PatchMapping("/venues/{venueId}")
    VenueResponse updateVenue(@AuthenticationPrincipal Jwt token, @PathVariable UUID venueId,
                              @RequestBody JsonNode body) {
        return VenueResponse.from(manageVenues.update(CallerResolver.of(token), new VenueId(venueId),
                WebRequests.venueChanges(body)));
    }

    @DeleteMapping("/venues/{venueId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteVenue(@AuthenticationPrincipal Jwt token, @PathVariable UUID venueId) {
        manageVenues.delete(CallerResolver.of(token), new VenueId(venueId));
    }
}
