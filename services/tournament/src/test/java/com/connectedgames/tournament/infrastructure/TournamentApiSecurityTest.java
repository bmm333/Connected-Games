package com.connectedgames.tournament.infrastructure;

import static com.connectedgames.tournament.application.AppFixtures.CHESS;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_A;
import static com.connectedgames.tournament.application.AppFixtures.ORG_A;
import static com.connectedgames.tournament.application.AppFixtures.ORG_B;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.connectedgames.tournament.TestcontainersConfiguration;
import com.connectedgames.tournament.application.port.in.ManageTournamentUseCase;
import com.connectedgames.tournament.application.port.in.NewTournament;
import com.connectedgames.tournament.application.port.out.GameTypeCatalog;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.standing.ScoringPolicy;
import com.connectedgames.tournament.domain.tournament.Seeding;
import com.connectedgames.tournament.domain.tournament.SingleEliminationSpec;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class TournamentApiSecurityTest {

    private static final String ISSUER = "connected-games-identity";
    private static final String AUDIENCE = "connected-games";
    private static final RSAKey KEY = key("one");
    private static final HttpServer JWKS = jwks();

    @TestConfiguration(proxyBeanMethods = false)
    static class Games {

        @Bean
        @Primary
        GameTypeCatalog stubCatalog() {
            return id -> OptionalInt.of(1);
        }
    }

    @DynamicPropertySource
    static void keys(DynamicPropertyRegistry registry) {
        registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                () -> "http://localhost:" + JWKS.getAddress().getPort() + "/jwks.json");
    }

    @AfterAll
    static void stop() {
        JWKS.stop(0);
    }

    @Value("${local.server.port}")
    private int port;
    @Autowired
    private ManageTournamentUseCase tournaments;
    @Autowired
    private JdbcTemplate jdbc;

    private final HttpClient http = HttpClient.newHttpClient();

    @BeforeEach
    void emptyTables() {
        jdbc.execute("truncate table tournament.tournament cascade");
    }

    private static RSAKey key(String id) {
        try {
            return new RSAKeyGenerator(2048).keyID(id).generate();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    private static HttpServer jwks() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            byte[] body = new JWKSet(KEY.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            server.createContext("/jwks.json", exchange -> {
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static JWTClaimsSet.Builder claims() {
        return new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .audience(AUDIENCE)
                .subject(UUID.randomUUID().toString())
                .issueTime(Date.from(Instant.now()))
                .expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .claim("kind", "USER")
                .claim("playerId", UUID.randomUUID().toString())
                .claim("roles", List.of(Map.of("role", "PLAYER")));
    }

    private static String manager(UUID organization) {
        return sign(claims().claim("roles", List.of(Map.of("role", "VENUE_MANAGER",
                "venueId", UUID.randomUUID().toString(), "organizationId", organization.toString()))).build(), KEY);
    }

    private static String player() {
        return sign(claims().build(), KEY);
    }

    private static String sign(JWTClaimsSet claims, RSAKey key) {
        try {
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(),
                    claims);
            jwt.sign(new RSASSASigner(key));
            return jwt.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    private HttpResponse<String> call(String path, String token) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private int status(String token) throws Exception {
        return call("/api/tournament/tournaments", token).statusCode();
    }

    private TournamentId draftOfA() {
        return tournaments.create(MANAGER_A, new NewTournament(ORG_A, null, CHESS, "Winter cup", null,
                new SingleEliminationSpec(Seeding.RANDOM, false), ScoringPolicy.DEFAULT, 2, null, null, null)).id();
    }

    @Test
    void aTokenSignedByIdentityIsAccepted() throws Exception {
        HttpResponse<String> response = call("/api/tournament/tournaments", player());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("[]");
    }

    @Test
    void withoutATokenItIsRefused() throws Exception {
        HttpResponse<String> response = call("/api/tournament/tournaments", null);

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.headers().firstValue("Content-Type").orElse(""))
                .startsWith("application/problem+json");
    }

    @Test
    void anotherIssuerIsRefused() throws Exception {
        assertThat(status(sign(claims().issuer("someone-else").build(), KEY))).isEqualTo(401);
        assertThat(status(sign(claims().issuer(null).build(), KEY))).isEqualTo(401);
    }

    @Test
    void anotherAudienceIsRefused() throws Exception {
        assertThat(status(sign(claims().audience("another-app").build(), KEY))).isEqualTo(401);
        assertThat(status(sign(claims().audience((String) null).build(), KEY))).isEqualTo(401);
    }

    @Test
    void anExpiredTokenIsRefused() throws Exception {
        JWTClaimsSet expired = claims().issueTime(Date.from(Instant.now().minusSeconds(900)))
                .expirationTime(Date.from(Instant.now().minusSeconds(600))).build();

        assertThat(status(sign(expired, KEY))).isEqualTo(401);
    }

    @Test
    void anotherKeyIsRefused() throws Exception {
        assertThat(status(sign(claims().build(), key("one")))).isEqualTo(401);
    }

    @Test
    void aDraftExistsOnlyForTheManagerOfItsOrganization() throws Exception {
        TournamentId id = draftOfA();
        String path = "/api/tournament/tournaments/" + id.value();

        assertThat(call(path, manager(ORG_A.value())).statusCode()).isEqualTo(200);
        assertThat(call(path, manager(ORG_B.value())).statusCode()).isEqualTo(404);
        assertThat(call(path, player()).statusCode()).isEqualTo(404);

        tournaments.publish(MANAGER_A, id);

        assertThat(call(path, player()).statusCode()).isEqualTo(200);
        assertThat(call(path + "/registrations", player()).body()).isEqualTo("[]");
        assertThat(call(path + "/matches", player()).body()).isEqualTo("[]");
        assertThat(call(path + "/standings", player()).body()).isEqualTo("[]");
        assertThat(call(path + "/matches/" + UUID.randomUUID(), player()).statusCode()).isEqualTo(404);
    }

    @Test
    void healthAndTheApiDescriptionArePublic() throws Exception {
        assertThat(call("/api/tournament/actuator/health", null).statusCode()).isEqualTo(200);
        assertThat(call("/api/tournament/v3/api-docs", null).statusCode()).isEqualTo(200);
    }

    @Test
    void theApiLivesUnderItsContextPath() throws Exception {
        assertThat(call("/tournaments", player()).statusCode()).isEqualTo(404);
    }
}
