package com.connectedgames.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class GatewayRoutingTest extends GatewayHarness {

    private final String token = TestIdentity.player();

    @ParameterizedTest
    @ValueSource(strings = {"identity", "catalog", "match", "tournament", "stats"})
    void eachPrefixGoesToItsServiceWithTheSamePathAndQuery(String name) throws Exception {
        HttpResponse<String> response = send("GET", "/api/" + name + "/things/42/parts?x=1&name=a%20b&x=2", token);

        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("{\"service\":\"" + name + "\"}");
        assertThat(reached()).hasSize(1);
        FakeService.Received received = SERVICES.get(name).received().get(0);
        assertThat(received.path()).isEqualTo("/api/" + name + "/things/42/parts");
        assertThat(received.query().split("&")).containsExactlyInAnyOrder("x=1", "name=a%20b", "x=2");
        assertThat(received.query().indexOf("x=1")).isLessThan(received.query().indexOf("x=2"));
        assertThat(received.method()).isEqualTo("GET");
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE"})
    void theMethodAndTheBodyArrive(String method) throws Exception {
        String body = method.equals("DELETE") ? null : "{\"name\":\"città\"}";

        send(method, "/api/tournament/tournaments/1", token, body);

        FakeService.Received received = TOURNAMENT.received().get(0);
        assertThat(received.method()).isEqualTo(method);
        assertThat(received.body()).isEqualTo(body == null ? "" : body);
    }

    @Test
    void theHeadersTheServicesNeedArrive() throws Exception {
        HttpRequest request = request("POST", "/api/tournament/tournaments", token, "{}")
                .header("Idempotency-Key", "00000000-0000-0000-0000-000000000001")
                .build();

        http.send(request, HttpResponse.BodyHandlers.ofString());

        FakeService.Received received = TOURNAMENT.received().get(0);
        assertThat(received.headers().getFirst("Authorization")).isEqualTo("Bearer " + token);
        assertThat(received.headers().getFirst("Idempotency-Key")).isEqualTo("00000000-0000-0000-0000-000000000001");
        assertThat(received.headers().getFirst("Content-Type")).startsWith("application/json");
    }

    @Test
    void theAnswerOfTheServiceComesBackAsItIs() throws Exception {
        TOURNAMENT.answers(exchange -> {
            exchange.getResponseHeaders().set("Idempotent-Replayed", "true");
            exchange.getResponseHeaders().set("Location", "/api/tournament/tournaments/7");
            FakeService.reply(exchange, 201, "application/json", "{\"id\":7}");
        });

        HttpResponse<String> response = send("POST", "/api/tournament/tournaments", token, "{}");

        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(response.body()).isEqualTo("{\"id\":7}");
        assertThat(response.headers().firstValue("Idempotent-Replayed")).contains("true");
        assertThat(response.headers().firstValue("Location")).contains("/api/tournament/tournaments/7");
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 401, 403, 404, 409, 422, 500, 503})
    void theErrorsOfTheServicePassThrough(int status) throws Exception {
        STATS.answers(exchange -> FakeService.reply(exchange, status, "application/problem+json",
                "{\"status\":" + status + ",\"detail\":\"from stats\"}"));

        HttpResponse<String> response = send("GET", "/api/stats/leaderboards", token);

        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(response.headers().firstValue("Content-Type").orElse("")).startsWith("application/problem+json");
        assertThat(response.body()).contains("from stats");
    }

    @Test
    void aRedirectOfAServiceIsNotFollowed() throws Exception {
        CATALOG.answers(exchange -> {
            exchange.getResponseHeaders().set("Location", STATS.url() + "/elsewhere");
            FakeService.reply(exchange, 302, "application/json", "{}");
        });

        HttpResponse<String> response = send("GET", "/api/catalog/organizations", token);

        assertThat(response.statusCode()).isEqualTo(302);
        assertThat(STATS.received()).isEmpty();
    }

    @Test
    void aPathOfNoServiceIsNotFound() throws Exception {
        HttpResponse<String> response = send("GET", "/api/nothing/here", token);

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(response.headers().firstValue("Content-Type").orElse("")).startsWith("application/problem+json");
        assertThat(reached()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/identity/actuator/health", "/api/catalog/actuator/prometheus",
            "/api/match/actuator", "/api/stats/actuator/env"})
    void theActuatorOfTheServicesIsNotExposed(String path) throws Exception {
        HttpResponse<String> response = send("GET", path, token);

        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.headers().firstValue("Content-Type").orElse("")).startsWith("application/problem+json");
        assertThat(reached()).isEmpty();
    }

    @Test
    void theHealthOfTheGatewayIsPublic() throws Exception {
        HttpResponse<String> response = send("GET", "/actuator/health", null);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("UP");
    }
}
