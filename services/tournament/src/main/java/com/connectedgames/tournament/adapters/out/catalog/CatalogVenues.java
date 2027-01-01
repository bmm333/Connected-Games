package com.connectedgames.tournament.adapters.out.catalog;

import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.connectedgames.tournament.application.port.out.CatalogUnavailableException;
import com.connectedgames.tournament.application.port.out.VenueCatalog;
import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.VenueId;

public final class CatalogVenues implements VenueCatalog {

    private final RestClient client;

    public CatalogVenues(RestClient client) {
        this.client = client;
    }

    @Override
    public Optional<OrganizationId> organizationOf(VenueId venue) {
        VenueResponse found;
        try {
            found = client.get()
                    .uri("/venues/{venueId}", venue.value())
                    .header(HttpHeaders.AUTHORIZATION, CallerToken.bearer())
                    .retrieve()
                    .body(VenueResponse.class);
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        } catch (RestClientException e) {
            throw new CatalogUnavailableException("The catalog does not answer", e);
        }
        if (found == null || found.organizationId() == null) {
            throw new CatalogUnavailableException("The catalog answered without the venue", null);
        }
        return Optional.of(new OrganizationId(found.organizationId()));
    }

    private record VenueResponse(UUID organizationId) {
    }
}
