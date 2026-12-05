package com.connectedgames.stats.adapters.in.web;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.nimbusds.jwt.JWTClaimsSet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

@WebMvcTest(StatsController.class)
@Import({SecurityConfiguration.class, StubUseCases.class})
class TokenClaimsTest {

    @DynamicPropertySource
    static void keys(DynamicPropertyRegistry registry) {
        TestIdentity.trust(registry);
    }

    @Autowired
    private MockMvc mvc;

    private int statusOf(String token) throws Exception {
        return mvc.perform(get("/leaderboard").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andReturn().getResponse().getStatus();
    }

    private static String signed(JWTClaimsSet.Builder claims) {
        return TestIdentity.sign(claims.build(), TestIdentity.KEY);
    }

    @Test
    void aTokenOfIdentityIsAccepted() throws Exception {
        assertThat(statusOf(TestIdentity.manager(UUID.randomUUID()))).isNotEqualTo(401);
    }

    @Test
    void aTokenOfAnotherIssuerIsRefused() throws Exception {
        assertThat(statusOf(signed(TestIdentity.claims().issuer("someone-else")))).isEqualTo(401);
    }

    @Test
    void aTokenForAnotherAudienceIsRefused() throws Exception {
        assertThat(statusOf(signed(TestIdentity.claims().audience("someone-else")))).isEqualTo(401);
    }

    @Test
    void aTokenWithoutAudienceIsRefused() throws Exception {
        assertThat(statusOf(signed(TestIdentity.claims().audience((String) null)))).isEqualTo(401);
    }
}
