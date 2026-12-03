package com.connectedgames.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "gateway.cors.allowed-origins=https://play.example")
class GatewayCorsOriginsTest extends GatewayHarness {

    private int statusFrom(String origin) throws Exception {
        return http.send(request("GET", "/api/match/matches/abc", null, null).header("Origin", origin).build(),
                HttpResponse.BodyHandlers.ofString()).statusCode();
    }

    @Test
    void theOriginsComeFromTheConfiguration() throws Exception {
        assertThat(statusFrom("https://play.example")).isEqualTo(200);
        assertThat(statusFrom("http://localhost:5173")).isEqualTo(403);
    }
}
