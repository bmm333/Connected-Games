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
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.connectedgames.tournament.application.port.out.CatalogUnavailableException;
import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.VenueId;

class CatalogVenuesTest {

    private static final VenueId BAR = new VenueId(new UUID(12, 1));
    private static final OrganizationId GROUP = new OrganizationId(new UUID(10, 1));
    private static final String URL = "http://catalog.test/api/catalog/venues/" + BAR.value();
    private static final String VENUE = """
            {"id": "%s", "organizationId": "%s", "name": "Bar Belvedere", "city": "Roma",
             "address": "Via Roma 1"}
            """.formatted(BAR.value(), GROUP.value());

    private MockRestServiceServer server;
    private CatalogVenues catalog;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://catalog.test/api/catalog");
        server = MockRestServiceServer.bindTo(builder).build();
        catalog = new CatalogVenues(builder.build());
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
    void givesTheOrganizationOfTheVenue() {
        server.expect(requestTo(URL)).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(VENUE, MediaType.APPLICATION_JSON));

        assertThat(catalog.organizationOf(BAR)).contains(GROUP);
        server.verify();
    }

    @Test
    void sendsTheTokenOfTheCaller() {
        signInWith("token-of-the-caller");
        server.expect(requestTo(URL)).andExpect(header("Authorization", "Bearer token-of-the-caller"))
                .andRespond(withSuccess(VENUE, MediaType.APPLICATION_JSON));

        catalog.organizationOf(BAR);

        server.verify();
    }

    @Test
    void aVenueTheCatalogDoesNotKnowHasNoOrganization() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(catalog.organizationOf(BAR)).isEmpty();
    }

    @Test
    void aFailureOfTheCatalogIsReported() {
        server.expect(requestTo(URL)).andRespond(withServerError());

        assertThatThrownBy(() -> catalog.organizationOf(BAR))
                .isInstanceOf(CatalogUnavailableException.class)
                .hasMessage("The catalog does not answer");
    }

    @Test
    void aRefusedTokenIsReportedAsAFailureOfTheCatalog() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> catalog.organizationOf(BAR)).isInstanceOf(CatalogUnavailableException.class);
    }

    @Test
    void aCatalogThatCannotBeReachedIsReported() {
        server.expect(requestTo(URL)).andRespond(request -> {
            throw new IOException("connection refused");
        });

        assertThatThrownBy(() -> catalog.organizationOf(BAR)).isInstanceOf(CatalogUnavailableException.class);
    }

    @Test
    void anAnswerWithoutAnOrganizationIsReported() {
        server.expect(requestTo(URL)).andRespond(withNoContent());

        assertThatThrownBy(() -> catalog.organizationOf(BAR))
                .isInstanceOf(CatalogUnavailableException.class)
                .hasMessage("The catalog answered without the venue");
    }

    @Test
    void withoutAnAccessTokenTheCatalogIsNotCalled() {
        SecurityContextHolder.clearContext();

        assertThatThrownBy(() -> catalog.organizationOf(BAR)).isInstanceOf(IllegalStateException.class);
        server.verify();
    }
}
