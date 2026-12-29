package com.connectedgames.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.yaml.snakeyaml.Yaml;

import com.nimbusds.jwt.JWTClaimsSet;

class GatewaySecurityTest extends GatewayHarness {

    private static final String SOME = "00000000-0000-0000-0000-000000000001";

    private static String expired() {
        return TestIdentity.sign(TestIdentity.claims()
                .issueTime(Date.from(Instant.now().minusSeconds(7200)))
                .expirationTime(Date.from(Instant.now().minusSeconds(3600)))
                .build(), TestIdentity.KEY);
    }

    static Stream<Arguments> badTokens() {
        JWTClaimsSet good = TestIdentity.claims().build();
        return Stream.of(
                Arguments.of("expired", expired()),
                Arguments.of("signed with another key", TestIdentity.sign(good, TestIdentity.key("other"))),
                Arguments.of("another issuer", TestIdentity.sign(
                        TestIdentity.claims().issuer("someone-else").build(), TestIdentity.KEY)),
                Arguments.of("another audience", TestIdentity.sign(
                        TestIdentity.claims().audience("someone-else").build(), TestIdentity.KEY)),
                Arguments.of("not a token", "abc.def.ghi"));
    }

    private static void unauthorized(HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(401);
        assertThat(response.headers().firstValue("Content-Type").orElse("")).startsWith("application/problem+json");
        assertThat(response.headers().firstValue("WWW-Authenticate").orElse("")).startsWith("Bearer");
        assertThat(response.body()).contains("\"status\":401");
        assertThat(reached()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
            "GET, /api/identity/users/me",
            "POST, /api/identity/sessions/logout",
            "GET, /api/identity/sessions",
            "GET, /api/identity/sessions/refresh",
            "GET, /api/identity/users",
            "DELETE, /api/match/matches/abc",
            "POST, /api/match/matches/abc",
            "GET, /api/match/matches/abc/other",
            "GET, /api/match/tables/abc",
            "POST, /api/match/tables/abc/seats",
            "DELETE, /api/match/tables/abc/seats/mine",
            "GET, /api/match/seat-requests/abc",
            "GET, /api/catalog/organizations",
            "GET, /api/catalog/tables/by-code",
            "GET, /api/catalog/tables/by-code/abc/more",
            "POST, /api/catalog/tables/by-code/abc",
            "GET, /api/tournament/tournaments",
            "GET, /api/stats/leaderboards",
            "GET, /api/nothing",
            "GET, /api/identity/.well-known/other",
            "GET, /something"})
    void withoutATokenNothingElseGetsThrough(String method, String path) throws Exception {
        unauthorized(send(method, path, null));
    }

    @ParameterizedTest
    @MethodSource("badTokens")
    void aTokenThatIsNotValidIsRefusedAtTheDoor(String name, String token) throws Exception {
        unauthorized(send("GET", "/api/tournament/tournaments", token));
    }

    @ParameterizedTest
    @CsvSource({
            "GET, /api/identity/users/me",
            "GET, /api/catalog/organizations",
            "GET, /api/tournament/tournaments",
            "GET, /api/stats/leaderboards"})
    void aValidTokenGetsThrough(String method, String path) throws Exception {
        assertThat(send(method, path, TestIdentity.player()).statusCode()).isEqualTo(200);
        assertThat(reached()).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({
            "POST, /api/identity/sessions",
            "POST, /api/identity/sessions/guest",
            "POST, /api/identity/sessions/refresh",
            "POST, /api/identity/devices/pair",
            "GET, /api/identity/.well-known/jwks.json"})
    void theRoutesThatDoNotUseATokenIgnoreAnOldOne(String method, String path) throws Exception {
        HttpResponse<String> response = send(method, path, expired(), method.equals("POST") ? "{}" : null);

        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        assertThat(IDENTITY.received()).hasSize(1);
        assertThat(IDENTITY.received().get(0).path()).isEqualTo(path);
    }

    @ParameterizedTest
    @CsvSource({
            "POST, /api/identity/users",
            "GET, /api/catalog/tables/by-code/ABC123",
            "GET, /api/match/tables/abc/current-match",
            "GET, /api/match/tables/abc/live",
            "GET, /api/match/matches/abc",
            "GET, /api/match/matches/abc/timeline"})
    void thePublicRoutesAcceptAnAnonymousCallButNotABadToken(String method, String path) throws Exception {
        String body = method.equals("POST") ? "{}" : null;

        assertThat(send(method, path, null, body).statusCode()).isEqualTo(200);
        assertThat(send(method, path, TestIdentity.player(), body).statusCode()).isEqualTo(200);
        assertThat(reached()).hasSize(2);

        forget();
        unauthorized(send(method, path, expired(), body));
    }

    @SuppressWarnings("unchecked")
    private static List<Arguments> operations() throws IOException {
        List<Arguments> operations = new ArrayList<>();
        for (String service : List.of("identity", "catalog", "match", "tournament", "stats")) {
            try (InputStream in = Files.newInputStream(Path.of("../../contracts/openapi/" + service + ".yaml"))) {
                Map<String, Object> contract = new Yaml().load(in);
                Object global = contract.get("security");
                ((Map<String, Map<String, Object>>) contract.get("paths")).forEach((path, item) ->
                        item.forEach((method, operation) -> {
                            if (!Set.of("get", "post", "put", "patch", "delete").contains(method)) {
                                return;
                            }
                            Object security = ((Map<String, Object>) operation).getOrDefault("security", global);
                            List<Object> alternatives = (List<Object>) security;
                            boolean open = alternatives.isEmpty()
                                    || alternatives.stream().anyMatch(each -> ((Map<?, ?>) each).isEmpty());
                            String concrete = "/api/" + service + path.replaceAll("\\{[^}]+}", SOME);
                            operations.add(Arguments.of(method.toUpperCase(), concrete, open));
                        }));
            }
        }
        return operations;
    }

    @ParameterizedTest(name = "{0} {1} public={2}")
    @MethodSource("operations")
    void theRulesAreTheOnesOfTheContracts(String method, String path, boolean open) throws Exception {
        HttpResponse<String> response = send(method, path, null,
                method.equals("POST") || method.equals("PUT") || method.equals("PATCH") ? "{}" : null);

        assertThat(response.statusCode()).as(response.body()).isEqualTo(open ? 200 : 401);
        assertThat(reached()).hasSize(open ? 1 : 0);
    }

    @Test
    void theContractsHaveTheOperationsWeExpectToCheck() throws Exception {
        assertThat(operations()).hasSizeGreaterThan(30);
        assertThat(operations().stream().filter(each -> (boolean) each.get()[2]).count()).isEqualTo(11);
    }
}
