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
import org.springframework.web.client.RestClientException;

import com.connectedgames.tournament.application.port.out.CatalogUnavailableException;
import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.TableId;
import com.connectedgames.tournament.domain.VenueId;

class CatalogTablesTest {

    private static final VenueId BAR = new VenueId(new UUID(12, 1));
    private static final TableId FOOSBALL_TABLE = new TableId(new UUID(14, 1));
    private static final TableId CHESS_TABLE = new TableId(new UUID(14, 2));
    private static final GameTypeId FOOSBALL = new GameTypeId(new UUID(11, 2));
    private static final GameTypeId CHESS = new GameTypeId(new UUID(11, 1));
    private static final String URL = "http://catalog.test/api/catalog/venues/" + BAR.value() + "/tables";
    private static final String TABLES = """
            [
              {"id": "%s", "venueId": "%s", "name": "Calciobalilla verde - Tavolo 2", "code": "BLV-2",
               "gameTypeId": "%s", "status": "FREE"},
              {"id": "%s", "venueId": "%s", "name": "Scacchiera 1", "code": "BLV-3",
               "gameTypeId": "%s", "status": "OCCUPIED"}
            ]
            """.formatted(FOOSBALL_TABLE.value(), BAR.value(), FOOSBALL.value(), CHESS_TABLE.value(), BAR.value(),
            CHESS.value());

    private MockRestServiceServer server;
    private CatalogTables catalog;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://catalog.test/api/catalog");
        server = MockRestServiceServer.bindTo(builder).build();
        catalog = new CatalogTables(builder.build());
        signInWith("manager-token");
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
    void givesTheGameTypeOfTheTable() {
        server.expect(requestTo(URL)).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(TABLES, MediaType.APPLICATION_JSON));

        assertThat(catalog.gameTypeOf(BAR, FOOSBALL_TABLE)).contains(FOOSBALL);
        server.verify();
    }

    @Test
    void eachTableOfTheVenueHasItsOwnGameType() {
        server.expect(requestTo(URL)).andRespond(withSuccess(TABLES, MediaType.APPLICATION_JSON));

        assertThat(catalog.gameTypeOf(BAR, CHESS_TABLE)).contains(CHESS);
    }

    @Test
    void aTableThatIsNotOfTheVenueHasNoGameType() {
        server.expect(requestTo(URL)).andRespond(withSuccess(TABLES, MediaType.APPLICATION_JSON));

        assertThat(catalog.gameTypeOf(BAR, new TableId(new UUID(14, 9)))).isEmpty();
    }

    @Test
    void aVenueWithoutTablesHasNoGameType() {
        server.expect(requestTo(URL)).andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        assertThat(catalog.gameTypeOf(BAR, FOOSBALL_TABLE)).isEmpty();
    }

    @Test
    void aTableWithoutAGameTypeIsForNoGame() {
        server.expect(requestTo(URL)).andRespond(withSuccess("""
                [{"id": "%s", "venueId": "%s", "name": "Tavolo", "code": "BLV-2", "status": "FREE"}]
                """.formatted(FOOSBALL_TABLE.value(), BAR.value()), MediaType.APPLICATION_JSON));

        assertThat(catalog.gameTypeOf(BAR, FOOSBALL_TABLE)).isEmpty();
    }

    @Test
    void aVenueTheCatalogDoesNotKnowHasNoTables() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(catalog.gameTypeOf(BAR, FOOSBALL_TABLE)).isEmpty();
    }

    @Test
    void sendsTheTokenOfTheCaller() {
        signInWith("token-of-the-caller");
        server.expect(requestTo(URL)).andExpect(header("Authorization", "Bearer token-of-the-caller"))
                .andRespond(withSuccess(TABLES, MediaType.APPLICATION_JSON));

        catalog.gameTypeOf(BAR, FOOSBALL_TABLE);

        server.verify();
    }

    @Test
    void aFailureOfTheCatalogIsReported() {
        server.expect(requestTo(URL)).andRespond(withServerError());

        assertThatThrownBy(() -> catalog.gameTypeOf(BAR, FOOSBALL_TABLE))
                .isInstanceOf(CatalogUnavailableException.class)
                .hasMessage("The catalog does not answer")
                .hasCauseInstanceOf(RestClientException.class);
    }

    @Test
    void aRefusedTokenIsReportedAsAFailureOfTheCatalog() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> catalog.gameTypeOf(BAR, FOOSBALL_TABLE))
                .isInstanceOf(CatalogUnavailableException.class);
    }

    @Test
    void aForbiddenAnswerIsReportedAsAFailureOfTheCatalog() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> catalog.gameTypeOf(BAR, FOOSBALL_TABLE))
                .isInstanceOf(CatalogUnavailableException.class);
    }

    @Test
    void aCatalogThatCannotBeReachedIsReported() {
        server.expect(requestTo(URL)).andRespond(request -> {
            throw new IOException("connection refused");
        });

        assertThatThrownBy(() -> catalog.gameTypeOf(BAR, FOOSBALL_TABLE))
                .isInstanceOf(CatalogUnavailableException.class);
    }

    @Test
    void anAnswerWithoutABodyIsReported() {
        server.expect(requestTo(URL)).andRespond(withNoContent());

        assertThatThrownBy(() -> catalog.gameTypeOf(BAR, FOOSBALL_TABLE))
                .isInstanceOf(CatalogUnavailableException.class)
                .hasMessage("The catalog answered without tables");
    }

    @Test
    void anAnswerThatIsNotAListOfTablesIsReported() {
        server.expect(requestTo(URL)).andRespond(withSuccess("{\"id\": \"%s\"}".formatted(FOOSBALL_TABLE.value()),
                MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> catalog.gameTypeOf(BAR, FOOSBALL_TABLE))
                .isInstanceOf(CatalogUnavailableException.class);
    }

    @Test
    void withoutAnAccessTokenTheCatalogIsNotCalled() {
        SecurityContextHolder.clearContext();

        assertThatThrownBy(() -> catalog.gameTypeOf(BAR, FOOSBALL_TABLE)).isInstanceOf(IllegalStateException.class);
        server.verify();
    }

    @Test
    void aCallerThatIsNotAJwtCannotCallTheCatalog() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("someone", "secret", List.of()));

        assertThatThrownBy(() -> catalog.gameTypeOf(BAR, FOOSBALL_TABLE)).isInstanceOf(IllegalStateException.class);
    }
}
