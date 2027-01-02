package com.connectedgames.tournament.infrastructure;

import static com.connectedgames.tournament.application.AppFixtures.CHESS;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_A;
import static com.connectedgames.tournament.application.AppFixtures.ORG_A;
import static com.connectedgames.tournament.application.AppFixtures.ORG_B;
import static com.connectedgames.tournament.application.AppFixtures.VENUE;
import static com.connectedgames.tournament.application.AppFixtures.VENUE_B;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.Date;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.connectedgames.tournament.TestcontainersConfiguration;
import com.connectedgames.tournament.application.port.in.ManageTournamentUseCase;
import com.connectedgames.tournament.application.port.in.NewTournament;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.standing.ScoringPolicy;
import com.connectedgames.tournament.domain.tournament.Seeding;
import com.connectedgames.tournament.domain.tournament.SingleEliminationSpec;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, StubCatalog.class})
class TournamentApiSecurityTest {

    @DynamicPropertySource
    static void keys(DynamicPropertyRegistry registry) {
        TestIdentity.trust(registry);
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

    private static String manager(UUID venue, UUID organization) {
        return TestIdentity.manager(venue, organization);
    }

    private static String player() {
        return TestIdentity.player();
    }

    private static String sign(JWTClaimsSet claims, RSAKey key) {
        return TestIdentity.sign(claims, key);
    }

    private static JWTClaimsSet.Builder claims() {
        return TestIdentity.claims();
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
        return tournaments.create(MANAGER_A, new NewTournament(ORG_A, Set.of(VENUE), CHESS, "Winter cup", null,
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
        assertThat(status(sign(claims().issuer("someone-else").build(), TestIdentity.KEY))).isEqualTo(401);
        assertThat(status(sign(claims().issuer(null).build(), TestIdentity.KEY))).isEqualTo(401);
    }

    @Test
    void anotherAudienceIsRefused() throws Exception {
        assertThat(status(sign(claims().audience("another-app").build(), TestIdentity.KEY))).isEqualTo(401);
        assertThat(status(sign(claims().audience((String) null).build(), TestIdentity.KEY))).isEqualTo(401);
    }

    @Test
    void anExpiredTokenIsRefused() throws Exception {
        JWTClaimsSet expired = claims().issueTime(Date.from(Instant.now().minusSeconds(900)))
                .expirationTime(Date.from(Instant.now().minusSeconds(600))).build();

        assertThat(status(sign(expired, TestIdentity.KEY))).isEqualTo(401);
    }

    @Test
    void anotherKeyIsRefused() throws Exception {
        assertThat(status(sign(claims().build(), TestIdentity.key("one")))).isEqualTo(401);
    }

    @Test
    void aDraftExistsOnlyForTheManagerOfItsOrganization() throws Exception {
        TournamentId id = draftOfA();
        String path = "/api/tournament/tournaments/" + id.value();

        assertThat(call(path, manager(VENUE.value(), ORG_A.value())).statusCode()).isEqualTo(200);
        assertThat(call(path, manager(VENUE_B.value(), ORG_B.value())).statusCode()).isEqualTo(404);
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
