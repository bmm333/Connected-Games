package com.connectedgames.catalog.adapters.out.match;

import com.connectedgames.catalog.application.port.out.MatchUnavailableException;
import com.connectedgames.catalog.domain.table.TableId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class MatchLiveMatchesTest {

    private static final TableId TABLE = new TableId(UUID.randomUUID());
    private static final String URL = "http://match.test/api/match/tables/" + TABLE.value() + "/current-match";

    private MockRestServiceServer server;
    private MatchLiveMatches liveMatches;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://match.test/api/match");
        server = MockRestServiceServer.bindTo(builder).build();
        liveMatches = new MatchLiveMatches(builder.build());
    }

    @AfterEach
    void everyRequestWasMade() {
        server.verify();
    }

    @Test
    void aCurrentMatchMeansTheTableIsPlaying() {
        server.expect(requestTo(URL)).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"matchId\":\"x\"}", MediaType.APPLICATION_JSON));

        assertThat(liveMatches.isPlaying(TABLE)).isTrue();
    }

    @Test
    void noCurrentMatchMeansTheTableIsNotPlaying() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.NOT_FOUND)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON).body("{\"status\":404}"));

        assertThat(liveMatches.isPlaying(TABLE)).isFalse();
    }

    @Test
    void anErrorOfMatchIsUnavailable() {
        server.expect(requestTo(URL)).andRespond(withServerError());

        assertThatThrownBy(() -> liveMatches.isPlaying(TABLE)).isInstanceOf(MatchUnavailableException.class);
    }

    @Test
    void aMatchServiceThatDoesNotAnswerIsUnavailable() {
        server.expect(requestTo(URL)).andRespond(withException(new IOException("connection refused")));

        assertThatThrownBy(() -> liveMatches.isPlaying(TABLE)).isInstanceOf(MatchUnavailableException.class);
    }
}
