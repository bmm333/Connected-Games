package com.connectedgames.catalog.adapters.out.match;

import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.connectedgames.catalog.application.port.out.LiveMatches;
import com.connectedgames.catalog.application.port.out.MatchUnavailableException;
import com.connectedgames.catalog.domain.table.TableId;

public final class MatchLiveMatches implements LiveMatches {

    private final RestClient client;

    public MatchLiveMatches(RestClient client) {
        this.client = client;
    }

    @Override
    public boolean isPlaying(TableId tableId) {
        try {
            return client.get()
                    .uri("/tables/{tableId}/current-match", tableId.value())
                    .exchange((request, response) -> {
                        if (response.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND)) {
                            return false;
                        }
                        if (response.getStatusCode().is2xxSuccessful()) {
                            return true;
                        }
                        throw new MatchUnavailableException("The match service answered " + response.getStatusCode(),
                                null);
                    });
        } catch (RestClientException e) {
            throw new MatchUnavailableException("The match service does not answer", e);
        }
    }
}
