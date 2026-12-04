package com.connectedgames.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class GatewayCorsTest extends GatewayHarness {

    private static final String WEB = "http://localhost:5173";

    private HttpResponse<String> preflight(String origin, String method, String headers) throws Exception {
        HttpRequest.Builder request = request("OPTIONS", "/api/tournament/tournaments", null, null)
                .header("Origin", origin)
                .header("Access-Control-Request-Method", method);
        if (headers != null) {
            request.header("Access-Control-Request-Headers", headers);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> from(String origin, String path, String token) throws Exception {
        return http.send(request("GET", path, token, null).header("Origin", origin).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://localhost:5173", "http://localhost:5174", "http://localhost:5175"})
    void theThreeSurfacesOfTheWebCanAsk(String origin) throws Exception {
        HttpResponse<String> response = preflight(origin, "POST", "authorization,content-type,idempotency-key");

        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).contains(origin);
        assertThat(response.headers().firstValue("Access-Control-Allow-Headers").orElse("").toLowerCase())
                .contains("authorization", "content-type", "idempotency-key");
        assertThat(response.headers().firstValue("Access-Control-Max-Age")).contains("3600");
        assertThat(response.headers().firstValue("Access-Control-Allow-Credentials")).isEmpty();
        assertThat(reached()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST", "PUT", "PATCH", "DELETE"})
    void theMethodsOfTheApiAreAllowed(String method) throws Exception {
        HttpResponse<String> response = preflight(WEB, method, "last-event-id");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Access-Control-Allow-Methods").orElse("")).contains(method);
    }

    @Test
    void otherMethodsAreNot() throws Exception {
        assertThat(preflight(WEB, "TRACE", null).statusCode()).isEqualTo(403);
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://evil.example", "http://localhost:9999", "https://localhost:5173", "null"})
    void anotherOriginIsRefused(String origin) throws Exception {
        HttpResponse<String> asked = preflight(origin, "GET", null);
        HttpResponse<String> called = from(origin, "/api/stats/leaderboards", TestIdentity.player());

        assertThat(asked.statusCode()).isEqualTo(403);
        assertThat(called.statusCode()).isEqualTo(403);
        assertThat(called.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
        assertThat(reached()).isEmpty();
    }

    @Test
    void anUnknownHeaderIsRefused() throws Exception {
        assertThat(preflight(WEB, "GET", "x-tenant-id").statusCode()).isEqualTo(403);
    }

    @Test
    void theAnswerOfACallCanBeReadByTheWeb() throws Exception {
        HttpResponse<String> response = from(WEB, "/api/stats/leaderboards", TestIdentity.player());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().allValues("Access-Control-Allow-Origin")).containsExactly(WEB);
        assertThat(response.headers().firstValue("Access-Control-Expose-Headers").orElse(""))
                .contains("Retry-After", "Location", "WWW-Authenticate", "Idempotent-Replayed");
        assertThat(reached()).hasSize(1);
    }

    @Test
    void aRefusalCanBeReadToo() throws Exception {
        HttpResponse<String> response = from(WEB, "/api/stats/leaderboards", null);

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).contains(WEB);
    }

    @Test
    void aCallThatIsNotFromABrowserHasNoCorsHeaders() throws Exception {
        HttpResponse<String> response = send("GET", "/api/stats/leaderboards", TestIdentity.player());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
    }
}
