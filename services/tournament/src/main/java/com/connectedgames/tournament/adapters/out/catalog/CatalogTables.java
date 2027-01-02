package com.connectedgames.tournament.adapters.out.catalog;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.connectedgames.tournament.application.port.out.CatalogUnavailableException;
import com.connectedgames.tournament.application.port.out.TableCatalog;
import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.TableId;
import com.connectedgames.tournament.domain.VenueId;

public final class CatalogTables implements TableCatalog {

    private static final ParameterizedTypeReference<List<TableResponse>> TABLES =
            new ParameterizedTypeReference<>() {
            };

    private final RestClient client;

    public CatalogTables(RestClient client) {
        this.client = client;
    }

    @Override
    public Optional<GameTypeId> gameTypeOf(VenueId venue, TableId table) {
        List<TableResponse> found;
        try {
            found = client.get()
                    .uri("/venues/{venueId}/tables", venue.value())
                    .header(HttpHeaders.AUTHORIZATION, CallerToken.bearer())
                    .retrieve()
                    .body(TABLES);
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        } catch (RestClientException e) {
            throw new CatalogUnavailableException("The catalog does not answer", e);
        }
        if (found == null) {
            throw new CatalogUnavailableException("The catalog answered without tables", null);
        }
        return found.stream()
                .filter(each -> table.value().equals(each.id()) && each.gameTypeId() != null)
                .map(each -> new GameTypeId(each.gameTypeId()))
                .findFirst();
    }

    private record TableResponse(UUID id, UUID gameTypeId) {
    }
}
