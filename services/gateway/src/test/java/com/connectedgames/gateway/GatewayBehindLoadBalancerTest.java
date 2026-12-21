package com.connectedgames.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

@ActiveProfiles("aws")
@TestPropertySource(properties = "gateway.rate-limit.max-requests=3")
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
public class GatewayBehindLoadBalancerTest extends GatewayHarness {
    private int loginFrom(String forwardedFor) throws Exception{
        return http.send(request("POST","/api/identity/sessions",null,"{}").header("X-Forwarded-For",forwardedFor).build(),
        HttpResponse.BodyHandlers.ofString()).statusCode();
    }
    @Test
    void everyClientHasItsOwnCount() throws Exception {
        for (int index = 0; index < 3; index++) {
            assertThat(loginFrom("203.0.113.7")).isEqualTo(200);
        }

        assertThat(loginFrom("203.0.113.7")).isEqualTo(429);
        assertThat(loginFrom("203.0.113.8")).isEqualTo(200);
    }

    @Test
    void anAddressInventedByTheClientDoesNotEscapeTheCount() throws Exception {
        for (int index = 0; index < 3; index++) {
            assertThat(loginFrom("198.51.100." + index + ", 203.0.113.7")).isEqualTo(200);
        }

        assertThat(loginFrom("198.51.100.99, 203.0.113.7")).isEqualTo(429);
    }
}
