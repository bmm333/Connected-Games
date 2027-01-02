package com.connectedgames.identity.adapters.out.catalog;

import com.connectedgames.identity.application.port.out.CatalogUnavailableException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class CatalogVenuesTest {

    private static final UUID VENUE = UUID.randomUUID();
    private static final UUID ORGANIZATION = UUID.randomUUID();
    private static final String URL = "http://catalog.test/api/catalog/venues/" + VENUE;

    private MockRestServiceServer server;
    private CatalogVenues venues;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://catalog.test/api/catalog");
        server = MockRestServiceServer.bindTo(builder).build();
        venues = new CatalogVenues(builder.build());
        Jwt jwt = Jwt.withTokenValue("admin-token").header("alg", "RS256").subject("admin")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    @AfterEach
    void tearDown() {
        server.verify();
        SecurityContextHolder.clearContext();
    }

    @Test
    void givesTheOrganizationOfAVenueAskingWithTheTokenOfTheCaller() {
        server.expect(requestTo(URL)).andExpect(header("Authorization", "Bearer admin-token"))
                .andRespond(withSuccess("""
                        {"id":"%s","name":"Bar Belvedere","city":"Roma","type":"PUBLIC","address":"Via del Belvedere 12",
                         "organizationId":"%s"}""".formatted(VENUE, ORGANIZATION), MediaType.APPLICATION_JSON));

        assertThat(venues.organizationOf(VENUE)).contains(ORGANIZATION);
    }

    @Test
    void aVenueThatCatalogDoesNotKnowHasNoOrganization() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.NOT_FOUND)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON).body("{\"status\":404}"));

        assertThat(venues.organizationOf(VENUE)).isEmpty();
    }

    @Test
    void anErrorOrNoAnswerOfCatalogIsUnavailable() {
        server.expect(requestTo(URL)).andRespond(withServerError());
        assertThatThrownBy(() -> venues.organizationOf(VENUE)).isInstanceOf(CatalogUnavailableException.class);

        server.reset();
        server.expect(requestTo(URL)).andRespond(withException(new IOException("connection refused")));
        assertThatThrownBy(() -> venues.organizationOf(VENUE)).isInstanceOf(CatalogUnavailableException.class);
    }
}
