package com.connectedgames.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.TestPropertySource;
import org.yaml.snakeyaml.Yaml;

@TestPropertySource(properties = "gateway.rate-limit.max-requests=3")
@Import(GatewayRateLimitTest.StoppedTime.class)
class GatewayRateLimitTest extends GatewayHarness {

    @TestConfiguration(proxyBeanMethods = false)
    static class StoppedTime {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock();
        }
    }

    private static final String LOGIN = "/api/identity/sessions";

    @Autowired
    private MutableClock clock;

    @BeforeEach
    void newWindow() {
        clock.advance(Duration.ofMinutes(5));
    }

    private HttpResponse<String> login() throws Exception {
        return send("POST", LOGIN, null, "{}");
    }

    @Test
    void afterTheLimitTheClientIsToldToWait() throws Exception {
        for (int index = 0; index < 3; index++) {
            assertThat(login().statusCode()).isEqualTo(200);
        }

        HttpResponse<String> refused = login();

        assertThat(refused.statusCode()).as(refused.body()).isEqualTo(429);
        assertThat(refused.headers().firstValue("Content-Type").orElse("")).startsWith("application/problem+json");
        assertThat(refused.headers().firstValue("Retry-After")).contains("60");
        assertThat(refused.body()).contains("\"status\":429");
        assertThat(IDENTITY.received()).hasSize(3);
    }

    @Test
    void theWaitIsWhatRemainsOfTheWindow() throws Exception {
        for (int index = 0; index < 3; index++) {
            login();
        }
        clock.advance(Duration.ofSeconds(49).plusMillis(500));

        assertThat(login().headers().firstValue("Retry-After")).contains("11");
    }

    @Test
    void theWaitIsNeverZero() throws Exception {
        for (int index = 0; index < 3; index++) {
            login();
        }
        clock.advance(Duration.ofMinutes(1).minusNanos(1000));

        assertThat(login().headers().firstValue("Retry-After")).contains("1");
    }

    @Test
    void whenTheWindowEndsTheClientCanCallAgain() throws Exception {
        for (int index = 0; index < 4; index++) {
            login();
        }
        clock.advance(Duration.ofMinutes(1));

        assertThat(login().statusCode()).isEqualTo(200);
    }

    @Test
    void theLimitedRoutesShareTheCountOfAClient() throws Exception {
        login();
        send("POST", "/api/identity/sessions/guest", null, "{}");
        send("POST", "/api/identity/sessions/refresh", null, "{}");

        assertThat(send("POST", "/api/identity/devices/pair", null, "{}").statusCode()).isEqualTo(429);
        assertThat(send("POST", "/api/identity/users", null, "{}").statusCode()).isEqualTo(429);
    }

    @Test
    void takingASeatIsCountedWithTheLoginsOfTheClient() throws Exception {
        String token = TestIdentity.player();
        String seats = "/api/match/tables/00000000-0000-0000-0000-000000000001/seats";
        login();
        login();

        assertThat(send("POST", seats, token, "{}").statusCode()).isEqualTo(200);
        assertThat(send("POST", seats, token, "{}").statusCode()).isEqualTo(429);
        assertThat(login().statusCode()).isEqualTo(429);
        assertThat(MATCH.received()).hasSize(1);
    }

    @Test
    void anEncodedPathDoesNotEscapeTheCount() throws Exception {
        for (int index = 0; index < 3; index++) {
            login();
        }

        assertThat(send("POST", "/api/identity/%73essions", null, "{}").statusCode()).isEqualTo(429);
    }

    @Test
    void theOtherRoutesAreNotCountedNorStopped() throws Exception {
        for (int index = 0; index < 10; index++) {
            assertThat(send("GET", "/api/match/matches/abc", null).statusCode()).isEqualTo(200);
            assertThat(send("GET", "/api/stats/leaderboards", TestIdentity.player()).statusCode()).isEqualTo(200);
        }
        assertThat(send("GET", LOGIN, null).statusCode()).isEqualTo(401);

        for (int index = 0; index < 3; index++) {
            assertThat(login().statusCode()).isEqualTo(200);
        }
    }

    @Test
    void aBrowserCanReadHowLongToWait() throws Exception {
        for (int index = 0; index < 3; index++) {
            login();
        }

        HttpResponse<String> refused = http.send(request("POST", LOGIN, null, "{}")
                .header("Origin", "http://localhost:5173").build(), HttpResponse.BodyHandlers.ofString());

        assertThat(refused.statusCode()).isEqualTo(429);
        assertThat(refused.headers().firstValue("Access-Control-Allow-Origin")).contains("http://localhost:5173");
        assertThat(refused.headers().firstValue("Access-Control-Expose-Headers").orElse("")).contains("Retry-After");
    }

    @SuppressWarnings("unchecked")
    private static List<Arguments> operations() throws IOException {
        List<Arguments> operations = new ArrayList<>();
        for (String service : List.of("identity", "catalog", "match", "tournament", "stats")) {
            try (InputStream in = Files.newInputStream(Path.of("../../contracts/openapi/" + service + ".yaml"))) {
                Map<String, Object> contract = new Yaml().load(in);
                ((Map<String, Map<String, Object>>) contract.get("paths")).forEach((path, item) ->
                        item.forEach((method, operation) -> {
                            if (!Set.of("get", "post", "put", "patch", "delete").contains(method)) {
                                return;
                            }
                            Map<Object, Object> responses = (Map<Object, Object>) ((Map<String, Object>) operation)
                                    .get("responses");
                            boolean limited = responses.keySet().stream().anyMatch(code -> "429".equals(code.toString()));
                            String concrete = "/api/" + service
                                    + path.replaceAll("\\{[^}]+}", "00000000-0000-0000-0000-000000000001");
                            operations.add(Arguments.of(method.toUpperCase(), concrete, limited));
                        }));
            }
        }
        return operations;
    }

    @ParameterizedTest(name = "{0} {1} limited={2}")
    @MethodSource("operations")
    void theLimitedRoutesAreTheOnesOfTheContracts(String method, String path, boolean limited) throws Exception {
        String body = method.equals("POST") || method.equals("PUT") || method.equals("PATCH") ? "{}" : null;
        String token = TestIdentity.player();
        HttpResponse<String> last = null;
        for (int index = 0; index < 4; index++) {
            last = send(method, path, token, body);
        }

        assertThat(last.statusCode()).as(last.body()).isEqualTo(limited ? 429 : 200);
    }

    @Test
    void theContractsHaveTheLimitedOperationsWeExpectToCheck() throws Exception {
        assertThat(operations().stream().filter(each -> (boolean) each.get()[2]).map(each -> each.get()[0] + " "
                + each.get()[1]).toList()).containsExactlyInAnyOrder(
                "POST /api/identity/sessions/guest",
                "POST /api/identity/sessions",
                "POST /api/identity/sessions/refresh",
                "POST /api/identity/users",
                "POST /api/identity/devices/pair",
                "POST /api/match/tables/00000000-0000-0000-0000-000000000001/seats");
    }
}
