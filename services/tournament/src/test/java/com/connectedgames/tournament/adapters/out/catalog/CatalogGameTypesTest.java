package com.connectedgames.tournament.adapters.out.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.connectedgames.tournament.application.port.out.CatalogUnavailableException;
import com.connectedgames.tournament.domain.GameTypeId;

class CatalogGameTypesTest {

    private static final String URL = "http://catalog.test/api/catalog/game-types";
    private static final GameTypeId CHESS = new GameTypeId(new UUID(11, 1));
    private static final GameTypeId FOOSBALL = new GameTypeId(new UUID(11, 2));
    private static final String GAME_TYPES = """
            [
              {"id": "00000000-0000-000b-0000-000000000001", "name": "Chess", "mode": "INDIVIDUAL",
               "participantsPerSide": 1, "pointsToWin": 1},
              {"id": "00000000-0000-000b-0000-000000000002", "name": "Foosball", "mode": "TEAM",
               "participantsPerSide": 2, "pointsToWin": 10}
            ]
            """;

    private MockRestServiceServer server;
    private CatalogGameTypes catalog;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://catalog.test/api/catalog");
        server = MockRestServiceServer.bindTo(builder).build();
        catalog = new CatalogGameTypes(builder.build());
        signInWith("player-token");
    }

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    private static void signInWith(String token) {
        Jwt jwt = Jwt.withTokenValue(token).header("alg", "RS256").subject("someone").issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60)).build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    @Test
    void givesTheParticipantsOfEachSideOfAGameType() {
        server.expect(requestTo(URL)).andRespond(withSuccess(GAME_TYPES, MediaType.APPLICATION_JSON));

        assertThat(catalog.participantsPerSide(FOOSBALL)).isEqualTo(OptionalInt.of(2));
        server.verify();
    }

    @Test
    void givesOneParticipantForAnIndividualGame() {
        server.expect(requestTo(URL)).andRespond(withSuccess(GAME_TYPES, MediaType.APPLICATION_JSON));

        assertThat(catalog.participantsPerSide(CHESS)).isEqualTo(OptionalInt.of(1));
    }

    @Test
    void anUnknownGameTypeHasNoParticipants() {
        server.expect(requestTo(URL)).andRespond(withSuccess(GAME_TYPES, MediaType.APPLICATION_JSON));

        assertThat(catalog.participantsPerSide(new GameTypeId(new UUID(11, 9)))).isEmpty();
    }

    @Test
    void anEmptyCatalogHasNoGameTypes() {
        server.expect(requestTo(URL)).andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        assertThat(catalog.participantsPerSide(CHESS)).isEmpty();
    }

    @Test
    void asksForTheGameTypesWithAGet() {
        server.expect(requestTo(URL)).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(GAME_TYPES, MediaType.APPLICATION_JSON));

        catalog.participantsPerSide(CHESS);

        server.verify();
    }

    @Test
    void sendsTheTokenOfTheCaller() {
        signInWith("token-of-the-caller");
        server.expect(requestTo(URL)).andExpect(header("Authorization", "Bearer token-of-the-caller"))
                .andRespond(withSuccess(GAME_TYPES, MediaType.APPLICATION_JSON));

        catalog.participantsPerSide(CHESS);

        server.verify();
    }

    @Test
    void aFailureOfTheCatalogIsReported() {
        server.expect(requestTo(URL)).andRespond(withServerError());

        assertThatThrownBy(() -> catalog.participantsPerSide(CHESS))
                .isInstanceOf(CatalogUnavailableException.class)
                .hasMessage("The catalog does not answer")
                .hasCauseInstanceOf(org.springframework.web.client.RestClientException.class);
    }

    @Test
    void aRefusedTokenIsReportedAsAFailureOfTheCatalog() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> catalog.participantsPerSide(CHESS))
                .isInstanceOf(CatalogUnavailableException.class);
    }

    @Test
    void aCatalogThatCannotBeReachedIsReported() {
        server.expect(requestTo(URL)).andRespond(request -> {
            throw new IOException("connection refused");
        });

        assertThatThrownBy(() -> catalog.participantsPerSide(CHESS))
                .isInstanceOf(CatalogUnavailableException.class);
    }

    @Test
    void anAnswerWithoutABodyIsReported() {
        server.expect(requestTo(URL)).andRespond(withNoContent());

        assertThatThrownBy(() -> catalog.participantsPerSide(CHESS))
                .isInstanceOf(CatalogUnavailableException.class)
                .hasMessage("The catalog answered without game types");
    }

    @Test
    void withoutAnAccessTokenTheCatalogIsNotCalled() {
        SecurityContextHolder.clearContext();

        assertThatThrownBy(() -> catalog.participantsPerSide(CHESS)).isInstanceOf(IllegalStateException.class);
        server.verify();
    }

    @Test
    void aCallerThatIsNotAJwtCannotCallTheCatalog() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("someone", "secret", List.of()));

        assertThatThrownBy(() -> catalog.participantsPerSide(CHESS)).isInstanceOf(IllegalStateException.class);
    }
}
