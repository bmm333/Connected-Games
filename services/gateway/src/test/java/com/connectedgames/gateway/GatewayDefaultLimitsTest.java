package com.connectedgames.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.util.unit.DataSize;

class GatewayDefaultLimitsTest extends GatewayHarness {

    @Autowired
    private Environment environment;

    @Test
    void aRequestOfOneMegabytePassesAndOneByteMoreDoesNot() throws Exception {
        String token = TestIdentity.player();

        HttpResponse<String> fits = send("POST", "/api/tournament/tournaments", token, "x".repeat(1_048_576));
        HttpResponse<String> over = send("POST", "/api/tournament/tournaments", token, "x".repeat(1_048_577));

        assertThat(fits.statusCode()).isEqualTo(200);
        assertThat(over.statusCode()).isEqualTo(413);
    }

    @Test
    void sixtyLoginsAMinuteAreAllowed() {
        assertThat(environment.getProperty("gateway.rate-limit.max-requests", Integer.class)).isEqualTo(60);
        assertThat(environment.getProperty("gateway.rate-limit.window", Duration.class))
                .isEqualTo(Duration.ofMinutes(1));
        assertThat(environment.getProperty("gateway.max-request-size", DataSize.class))
                .isEqualTo(DataSize.ofMegabytes(1));
    }
}
