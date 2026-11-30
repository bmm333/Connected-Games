package com.connectedgames.tournament.adapters.out.catalog;

import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.connectedgames.tournament.application.port.out.CatalogUnavailableException;
import com.connectedgames.tournament.application.port.out.GameTypeCatalog;
import com.connectedgames.tournament.domain.GameTypeId;

public final class CatalogGameTypes implements GameTypeCatalog {

    private static final ParameterizedTypeReference<List<GameTypeResponse>> GAME_TYPES =
            new ParameterizedTypeReference<>() {
            };

    private final RestClient client;

    public CatalogGameTypes(RestClient client) {
        this.client = client;
    }

    @Override
    public OptionalInt participantsPerSide(GameTypeId id) {
        List<GameTypeResponse> gameTypes;
        try {
            gameTypes = client.get()
                    .uri("/game-types")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken())
                    .retrieve()
                    .body(GAME_TYPES);
        } catch (RestClientException e) {
            throw new CatalogUnavailableException("The catalog does not answer", e);
        }
        if (gameTypes == null) {
            throw new CatalogUnavailableException("The catalog answered without game types", null);
        }
        return gameTypes.stream()
                .filter(gameType -> id.value().equals(gameType.id()))
                .mapToInt(GameTypeResponse::participantsPerSide)
                .findFirst();
    }

    private static String accessToken() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken jwt) {
            return jwt.getToken().getTokenValue();
        }
        throw new IllegalStateException("There is no access token to call the catalog");
    }

    private record GameTypeResponse(UUID id, int participantsPerSide) {
    }
}
