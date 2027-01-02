package com.connectedgames.tournament.infrastructure;

import static com.connectedgames.tournament.application.AppFixtures.ADMIN;
import static com.connectedgames.tournament.application.AppFixtures.FOOSBALL;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_A;
import static com.connectedgames.tournament.application.AppFixtures.ORG_A;
import static com.connectedgames.tournament.application.AppFixtures.VENUE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import com.connectedgames.tournament.TestcontainersConfiguration;
import com.connectedgames.tournament.application.port.in.ManageTournamentUseCase;
import com.connectedgames.tournament.application.port.in.NewTournament;
import com.connectedgames.tournament.application.port.out.CatalogUnavailableException;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.standing.ScoringPolicy;
import com.connectedgames.tournament.domain.tournament.Seeding;
import com.connectedgames.tournament.domain.tournament.SingleEliminationSpec;
import com.connectedgames.tournament.domain.tournament.Tournament;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class TournamentCatalogWiringTest {

    private static final List<String> received = new CopyOnWriteArrayList<>();
    private static HttpServer catalog;

    @BeforeAll
    static void startCatalog() throws IOException {
        catalog = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        catalog.createContext("/api/catalog/game-types", exchange -> {
            received.add(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath() + " "
                    + exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] body = """
                    [{"id": "00000000-0000-000b-0000-000000000002", "name": "Foosball", "mode": "TEAM",
                      "participantsPerSide": 2, "pointsToWin": 10}]
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        catalog.createContext("/api/catalog/venues", TournamentCatalogWiringTest::venue);
        catalog.start();
    }

    private static void venue(HttpExchange exchange) throws IOException {
        received.add(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath() + " "
                + exchange.getRequestHeaders().getFirst("Authorization"));
        if (!exchange.getRequestURI().getPath().endsWith("/" + VENUE.value())) {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
            return;
        }
        byte[] body = """
                {"id": "%s", "organizationId": "%s", "name": "Bar Belvedere", "city": "Roma"}
                """.formatted(VENUE.value(), ORG_A.value()).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }

    @AfterAll
    static void stopCatalog() {
        catalog.stop(0);
    }

    @DynamicPropertySource
    static void catalogUrl(DynamicPropertyRegistry registry) {
        registry.add("tournament.catalog.url",
                () -> "http://127.0.0.1:" + catalog.getAddress().getPort() + "/api/catalog");
    }

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
        received.clear();
    }

    @Autowired
    private ManageTournamentUseCase tournaments;

    private static void signInWith(String token) {
        Jwt jwt = Jwt.withTokenValue(token).header("alg", "RS256").subject("manager").issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60)).build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    private static NewTournament request() {
        return request(Set.of(VENUE));
    }

    private static NewTournament request(Set<VenueId> venues) {
        return new NewTournament(ORG_A, venues, FOOSBALL, "Winter cup", null,
                new SingleEliminationSpec(Seeding.MANUAL, false), ScoringPolicy.DEFAULT, 2, null, null, null);
    }

    @Test
    void theCatalogOfTheConfiguredAddressDecidesTheSquadSize() {
        signInWith("manager-token");
        Instant before = Instant.now();

        Tournament created = tournaments.create(MANAGER_A, request());

        assertThat(created.setup().squadSize()).isEqualTo(2);
        assertThat(received).containsExactly("GET /api/catalog/venues/" + VENUE.value() + " Bearer manager-token",
                "GET /api/catalog/game-types Bearer manager-token");
        assertThat(created.createdAt()).isBetween(before, Instant.now());
    }

    @Test
    void withoutATokenNothingIsCreatedAndTheCatalogIsNotCalled() {
        assertThatThrownBy(() -> tournaments.create(MANAGER_A, request()))
                .isInstanceOf(IllegalStateException.class);

        assertThat(received).isEmpty();
    }

    @Test
    void aCatalogThatIsDownIsReported() {
        signInWith("manager-token");
        catalog.removeContext("/api/catalog/game-types");
        try {
            assertThatThrownBy(() -> tournaments.create(MANAGER_A, request()))
                    .isInstanceOf(CatalogUnavailableException.class);
        } finally {
            catalog.createContext("/api/catalog/game-types", exchange -> {
                exchange.sendResponseHeaders(500, -1);
                exchange.close();
            });
        }
    }

    @Test
    void aVenueTheCatalogDoesNotKnowIsRefused() {
        signInWith("manager-token");
        VenueId unknown = new VenueId(UUID.randomUUID());

        assertThatThrownBy(() -> tournaments.create(ADMIN, request(Set.of(unknown))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("does not exist");
        assertThat(received).containsExactly("GET /api/catalog/venues/" + unknown.value() + " Bearer manager-token");
    }

    @Test
    void aCatalogThatDoesNotAnswerForTheVenuesIsReported() {
        signInWith("manager-token");
        catalog.removeContext("/api/catalog/venues");
        catalog.createContext("/api/catalog/venues", exchange -> {
            exchange.sendResponseHeaders(500, -1);
            exchange.close();
        });
        try {
            assertThatThrownBy(() -> tournaments.create(MANAGER_A, request()))
                    .isInstanceOf(CatalogUnavailableException.class);
        } finally {
            catalog.removeContext("/api/catalog/venues");
            catalog.createContext("/api/catalog/venues", TournamentCatalogWiringTest::venue);
        }
    }
}
