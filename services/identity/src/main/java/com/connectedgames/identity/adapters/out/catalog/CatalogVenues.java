package com.connectedgames.identity.adapters.out.catalog;

import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.connectedgames.identity.application.port.out.CatalogUnavailableException;
import com.connectedgames.identity.application.port.out.VenueDirectory;

public final class CatalogVenues implements VenueDirectory {

    private final RestClient client;

    public CatalogVenues(RestClient client) {
        this.client = client;
    }

    @Override
    public Optional<UUID> organizationOf(UUID venueId) {
        try {
            return client.get()
                    .uri("/venues/{venueId}", venueId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken())
                    .exchange((request, response) -> {
                        if (response.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND)) {
                            return Optional.<UUID>empty();
                        }
                        if (!response.getStatusCode().is2xxSuccessful()) {
                            throw new CatalogUnavailableException("The catalog answered " + response.getStatusCode(),
                                    null);
                        }
                        VenueResponse venue = response.bodyTo(VenueResponse.class);
                        if (venue == null || venue.organizationId() == null) {
                            throw new CatalogUnavailableException("The catalog answered without an organization", null);
                        }
                        return Optional.of(venue.organizationId());
                    });
        } catch (RestClientException e) {
            throw new CatalogUnavailableException("The catalog does not answer", e);
        }
    }

    private static String accessToken() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken jwt) {
            return jwt.getToken().getTokenValue();
        }
        throw new IllegalStateException("There is no access token to call the catalog");
    }

    private record VenueResponse(UUID id, UUID organizationId) {
    }
}
